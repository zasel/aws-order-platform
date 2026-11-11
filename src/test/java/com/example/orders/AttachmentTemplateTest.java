package com.example.orders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AttachmentTemplateTest {
    JsonNode resources() throws Exception { return new ObjectMapper(new YAMLFactory()).readTree(Path.of("template.yaml").toFile()).path("Resources"); }
    Set<String> strings(JsonNode n) { return StreamSupport.stream(n.spliterator(), false).map(JsonNode::asText).collect(Collectors.toSet()); }
    @Test void privateKmsBucketHasTransportEncryptionAndSignatureGuards() throws Exception {
        var r = resources(); var bucket = r.path("OrderAttachmentsBucket"); var p = bucket.path("Properties");
        assertEquals("Retain", bucket.path("DeletionPolicy").asText()); assertEquals("Retain", bucket.path("UpdateReplacePolicy").asText());
        for (String n : Set.of("BlockPublicAcls", "IgnorePublicAcls", "BlockPublicPolicy", "RestrictPublicBuckets")) assertTrue(p.path("PublicAccessBlockConfiguration").path(n).asBoolean());
        assertEquals("BucketOwnerEnforced", p.path("OwnershipControls").path("Rules").get(0).path("ObjectOwnership").asText());
        assertEquals("Enabled", p.path("VersioningConfiguration").path("Status").asText());
        var enc = p.path("BucketEncryption").path("ServerSideEncryptionConfiguration").get(0);
        assertFalse(enc.path("BucketKeyEnabled").asBoolean(true));
        assertEquals("aws:kms", enc.path("ServerSideEncryptionByDefault").path("SSEAlgorithm").asText());
        assertEquals("AttachmentKey.Arn", enc.path("ServerSideEncryptionByDefault").path("KMSMasterKeyID").asText());
        assertEquals(7, p.path("LifecycleConfiguration").path("Rules").get(0).path("ExpirationInDays").asInt());
        assertEquals(7, p.path("LifecycleConfiguration").path("Rules").get(0).path("NoncurrentVersionExpiration").path("NoncurrentDays").asInt());
        assertTrue(p.path("LifecycleConfiguration").path("Rules").get(1).path("ExpiredObjectDeleteMarker").asBoolean());
        var policy = r.path("OrderAttachmentsBucketPolicy").path("Properties").path("PolicyDocument").path("Statement");
        assertEquals(4, policy.size());
        assertEquals("false", policy.get(0).path("Condition").path("Bool").path("aws:SecureTransport").asText());
        assertEquals(300000, policy.get(3).path("Condition").path("NumericGreaterThan").path("s3:signatureAge").asInt());
        assertEquals("REST-QUERY-STRING", policy.get(3).path("Condition").path("StringEquals").path("s3:authType").asText());
    }
    @Test void generatedSecretAndKmsUseHaveTightServiceAndContextBoundaries() throws Exception {
        var r = resources(); var key = r.path("AttachmentKey"); var secret = r.path("AttachmentSigningSecret");
        assertTrue(key.path("Properties").path("EnableKeyRotation").asBoolean());
        assertEquals("Retain", key.path("DeletionPolicy").asText()); assertEquals("Retain", secret.path("DeletionPolicy").asText());
        assertFalse(secret.path("Properties").has("SecretString"));
        assertEquals(64, secret.path("Properties").path("GenerateSecretString").path("PasswordLength").asInt());
        assertEquals("AttachmentKey.Arn", secret.path("Properties").path("KmsKeyId").asText());
        var st = r.path("AttachmentRole").path("Properties").path("Policies").get(0).path("PolicyDocument").path("Statement");
        assertEquals(6, st.size()); assertEquals("dynamodb:GetItem", st.get(0).path("Action").asText());
        assertEquals(Set.of("s3:GetObject", "s3:PutObject"), strings(st.get(1).path("Action")));
        assertTrue(st.get(1).path("Resource").asText().endsWith("/orders/*"));
        assertEquals(Set.of("kms:Decrypt", "kms:GenerateDataKey"), strings(st.get(2).path("Action")));
        assertTrue(st.get(2).path("Condition").path("StringEquals").path("kms:ViaService").asText().startsWith("s3."));
        assertTrue(st.get(2).path("Condition").path("StringLike").path("kms:EncryptionContext:aws:s3:arn").asText().endsWith("/orders/*"));
        assertEquals("secretsmanager:GetSecretValue", st.get(3).path("Action").asText());
        assertEquals("AttachmentSigningSecret", st.get(3).path("Resource").asText());
        assertEquals("kms:Decrypt", st.get(4).path("Action").asText());
        assertEquals("AttachmentSigningSecret", st.get(4).path("Condition").path("StringEquals").path("kms:EncryptionContext:SecretARN").asText());
        assertTrue(st.get(5).path("Resource").asText().endsWith(":log-stream:*"));
        for (var statement : st) assertNotEquals("*", statement.path("Resource").asText());
    }
    @Test void endpointsRetainJwtAuthAndAddNoPipelineOrWorkflowTriggers() throws Exception {
        var r = resources(); var fn = r.path("AttachmentFunction").path("Properties");
        assertEquals("AttachmentRole.Arn", fn.path("Role").asText());
        var events = fn.path("Events"); assertEquals(2, events.size());
        assertEquals(Set.of("orders/write"), strings(events.path("UploadUrl").path("Properties").path("Auth").path("AuthorizationScopes")));
        assertEquals(Set.of("orders/read"), strings(events.path("DownloadUrl").path("Properties").path("Auth").path("AuthorizationScopes")));
        assertFalse(r.path("OrderWorkflow").path("Properties").has("Events"));
        for (var resource : r) assertNotEquals("AWS::SNS::Subscription", resource.path("Type").asText());
    }
}
