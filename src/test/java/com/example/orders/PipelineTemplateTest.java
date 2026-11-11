package com.example.orders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PipelineTemplateTest {
    JsonNode load(String path) throws Exception { return new ObjectMapper(new YAMLFactory()).readTree(Path.of(path).toFile()); }
    @Test void pipelineIsOptInManualOnlyAndNeverCreatesAConnection() throws Exception {
        var t = load("cicd/pipeline.yaml");
        assertEquals("false", t.path("Parameters").path("EnablePipeline").path("Default").asText());
        for (var r : t.path("Resources")) {
            assertEquals("ProvisionPipeline", r.path("Condition").asText());
            assertFalse(r.path("Type").asText().contains("Connection"));
            assertFalse(r.path("Type").asText().contains("Webhook"));
            assertFalse(r.path("Type").asText().contains("Events::Rule"));
        }
        var pipeline = t.path("Resources").path("OrderPipeline").path("Properties");
        assertEquals("V2", pipeline.path("PipelineType").asText()); assertEquals("QUEUED", pipeline.path("ExecutionMode").asText());
        assertFalse(pipeline.path("RestartExecutionOnUpdate").asBoolean(true)); assertFalse(pipeline.has("Triggers"));
        var stages = pipeline.path("Stages");
        assertEquals("false", stages.get(0).path("Actions").get(0).path("Configuration").path("DetectChanges").asText());
        assertEquals("Manual", stages.get(2).path("Actions").get(0).path("ActionTypeId").path("Provider").asText());
        assertEquals("CHANGE_SET_REPLACE", stages.get(3).path("Actions").get(0).path("Configuration").path("ActionMode").asText());
        assertEquals("Manual", stages.get(4).path("Actions").get(0).path("ActionTypeId").path("Provider").asText());
        assertEquals("CHANGE_SET_EXECUTE", stages.get(5).path("Actions").get(0).path("Configuration").path("ActionMode").asText());
    }
    @Test void buildspecTestsAndPackagesButCannotDeployOrArchiveSecrets() throws Exception {
        var b = load("buildspec.yml");
        assertEquals("corretto17", b.path("phases").path("install").path("runtime-versions").path("java").asText());
        List<String> commands = new ArrayList<>();
        b.path("phases").forEach(phase -> phase.path("commands").forEach(command -> commands.add(command.asText())));
        assertTrue(commands.stream().anyMatch(s -> s.contains("mvn -B -ntp clean test")));
        assertTrue(commands.stream().anyMatch(s -> s.startsWith("sam build ")));
        assertTrue(commands.stream().anyMatch(s -> s.startsWith("sam validate --lint ")));
        assertTrue(commands.stream().anyMatch(s -> s.startsWith("sam package ")));
        assertFalse(commands.stream().anyMatch(s -> s.contains("sam deploy") || s.contains("execute-change-set") || s.contains("create-change-set")));
        Set<String> allowed = Set.of("packaged.yaml", "stack-configuration.json", "review-summary.json", "checksums.sha256");
        assertEquals(4, b.path("artifacts").path("files").size());
        for (var name : b.path("artifacts").path("files")) assertTrue(allowed.contains(name.asText()));
        assertEquals(".aws-sam/release", b.path("artifacts").path("base-directory").asText());
    }
    @Test void buildRoleHasNoDeploymentOrSecretPermissionsAndNoAdminPolicy() throws Exception {
        var t = load("cicd/pipeline.yaml");
        var statements = t.path("Resources").path("BuildRole").path("Properties").path("Policies").get(0).path("PolicyDocument").path("Statement");
        for (var st : statements) {
            assertNotEquals("*", st.path("Resource").asText());
            for (var action : st.path("Action")) {
                String a = action.asText();
                assertFalse(a.startsWith("iam:") || a.startsWith("secretsmanager:") || a.startsWith("lambda:") || a.contains("ChangeSet"));
            }
        }
        assertFalse(t.path("Resources").toString().contains("AdministratorAccess"));
        assertFalse(t.path("Resources").path("BuildProject").path("Properties").path("Environment").path("PrivilegedMode").asBoolean(true));
    }
    @Test void cloudFormationRoleCannotCreateOrDeleteApplicationFunctionsOrTouchDataServices() throws Exception {
        var t = load("cicd/deployment-role.yaml");
        assertEquals("false", t.path("Parameters").path("EnableDeploymentRole").path("Default").asText());
        var role = t.path("Resources").path("CloudFormationReleaseRole"); assertEquals("ProvisionRole", role.path("Condition").asText());
        var st = role.path("Properties").path("Policies").get(0).path("PolicyDocument").path("Statement");
        boolean boundaryRequired = false;
        for (var statement : st) {
            String actions = statement.path("Action").toString();
            assertFalse(actions.contains("lambda:CreateFunction") || actions.contains("lambda:UpdateFunctionConfiguration") || actions.contains("iam:AttachRolePolicy"));
            assertFalse(actions.contains("dynamodb:") || actions.contains("kms:") || actions.contains("secretsmanager:") || actions.contains("sns:") || actions.contains("sqs:"));
            if (actions.contains("lambda:DeleteFunction")) assertTrue(statement.path("Resource").asText().endsWith(":*"));
            if ("*".equals(statement.path("Resource").asText())) assertTrue(actions.contains("codedeploy:StopDeployment"));
            if (actions.contains("iam:CreateRole")) {
                assertEquals("ReadDeploymentBoundary", statement.path("Condition").path("StringEquals").path("iam:PermissionsBoundary").asText());
                boundaryRequired = true;
            }
        }
        assertTrue(boundaryRequired);
    }
}
