package com.example.orders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AppSyncTemplateTest {
    @Test void independentReadOnlyFanoutHasNarrowPermissionsAndSeparatePublicClient() throws Exception {
        var resources = new ObjectMapper(new YAMLFactory()).readTree(Path.of("template.yaml").toFile()).path("Resources");
        var api = resources.path("OrderGraphqlApi").path("Properties");
        assertEquals("AMAZON_COGNITO_USER_POOLS", api.path("AuthenticationType").asText());
        assertEquals("AWS_IAM", api.path("AdditionalAuthenticationProviders").get(0).path("AuthenticationType").asText());
        assertFalse(resources.path("DashboardUserPoolClient").path("Properties").path("GenerateSecret").asBoolean(true));
        var statements = resources.path("AppSyncPublisherRole").path("Properties").path("Policies").get(0).path("PolicyDocument").path("Statement");
        assertEquals(3, statements.size()); assertEquals("dynamodb:GetItem", statements.get(0).path("Action").asText());
        assertEquals("appsync:GraphQL", statements.get(1).path("Action").asText());
        assertTrue(statements.get(1).path("Resource").asText().endsWith("/types/Mutation/fields/publishOrderUpdate"));
        assertTrue(statements.get(2).path("Resource").asText().endsWith(":log-stream:*"));
        var existingTarget = resources.path("OrderProcessedRule").path("Properties").path("Targets").get(0);
        assertEquals("NotificationQueue.Arn", existingTarget.path("Arn").asText());
        var newTarget = resources.path("OrderDashboardRule").path("Properties").path("Targets").get(0);
        assertEquals("AppSyncPublisherFunction.Arn", newTarget.path("Arn").asText());
        assertTrue(resources.path("AppSyncGetOrderResolver").path("Properties").path("RequestMappingTemplate").asText().contains("\"consistentRead\":true"));
        assertEquals("NONE", resources.path("AppSyncNoneDataSource").path("Properties").path("Type").asText());
    }
}
