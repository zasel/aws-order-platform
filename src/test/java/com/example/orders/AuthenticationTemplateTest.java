package com.example.orders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Security contract checks for the gateway configuration; JWT enforcement is tested after deployment. */
class AuthenticationTemplateTest {
    private static JsonNode template;

    @BeforeAll static void loadTemplate() throws Exception {
        template = new ObjectMapper(new YAMLFactory()).readTree(Path.of("template.yaml").toFile());
    }

    private JsonNode resource(String name) { return template.path("Resources").path(name); }
    private JsonNode properties(String name) { return resource(name).path("Properties"); }
    private Set<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).collect(Collectors.toSet());
    }

    @Test void everyHttpRouteRequiresJwtAndItsOwnAccessScope() {
        int[] routes = {0};
        template.path("Resources").forEach(resource -> resource.path("Properties").path("Events").forEach(event -> {
            if (!"HttpApi".equals(event.path("Type").asText())) return;
            routes[0]++;
            var props = event.path("Properties");
            assertEquals("OrdersApi", props.path("ApiId").asText());
            assertEquals("CognitoJwtAuthorizer", props.path("Auth").path("Authorizer").asText());
            String expected = props.path("Path").asText().endsWith("/attachments/download-url") ? "orders/read" : switch (props.path("Method").asText()) {
                case "POST" -> "orders/write";
                case "GET" -> "orders/read";
                default -> throw new AssertionError("Unexpected HTTP route");
            };
            assertEquals(Set.of(expected), strings(props.path("Auth").path("AuthorizationScopes")));
        }));
        assertEquals(4, routes[0]);
    }

    @Test void gatewayValidatesCognitoIssuerClientAndScopesByDefault() {
        var auth = properties("OrdersApi").path("Auth");
        assertEquals("CognitoJwtAuthorizer", auth.path("DefaultAuthorizer").asText());
        var authorizer = auth.path("Authorizers").path("CognitoJwtAuthorizer");
        assertEquals("$request.header.Authorization", authorizer.path("IdentitySource").asText());
        assertEquals("https://cognito-idp.${AWS::Region}.${AWS::URLSuffix}/${OrdersUserPool}",
            authorizer.path("JwtConfiguration").path("issuer").asText());
        assertEquals(Set.of("OrdersUserPoolClient"), strings(authorizer.path("JwtConfiguration").path("audience")));
        assertEquals(Set.of("orders/read"), strings(authorizer.path("AuthorizationScopes")));
    }

    @Test void publicClientUsesOnlyAuthorizationCodeAndExactPostmanRedirect() {
        var client = properties("OrdersUserPoolClient");
        assertTrue(client.has("GenerateSecret"));
        assertFalse(client.path("GenerateSecret").asBoolean());
        assertTrue(client.path("AllowedOAuthFlowsUserPoolClient").asBoolean());
        assertEquals(Set.of("code"), strings(client.path("AllowedOAuthFlows")));
        assertEquals(Set.of("https://oauth.pstmn.io/v1/browser-callback"), strings(client.path("CallbackURLs")));
        assertEquals("https://oauth.pstmn.io/v1/browser-callback", client.path("DefaultRedirectURI").asText());
        assertEquals(Set.of("ALLOW_REFRESH_TOKEN_AUTH"), strings(client.path("ExplicitAuthFlows")));
        assertEquals("OrdersResourceServer", resource("OrdersUserPoolClient").path("DependsOn").asText());
    }

    @Test void clientScopesMatchDefinedResourceServer() {
        var server = properties("OrdersResourceServer");
        assertEquals("OrdersUserPool", server.path("UserPoolId").asText());
        String prefix = server.path("Identifier").asText() + "/";
        Set<String> scopes = StreamSupport.stream(server.path("Scopes").spliterator(), false)
            .map(scope -> prefix + scope.path("ScopeName").asText()).collect(Collectors.toSet());
        assertEquals(Set.of("orders/read", "orders/write"), scopes);
        assertTrue(strings(properties("OrdersUserPoolClient").path("AllowedOAuthScopes")).containsAll(scopes));
    }

    @Test void managedLoginHasTierDomainAndClientBranding() {
        assertEquals("ESSENTIALS", properties("OrdersUserPool").path("UserPoolTier").asText());
        assertEquals(2, properties("OrdersUserPoolDomain").path("ManagedLoginVersion").asInt());
        assertEquals("${CognitoDomainPrefix}-${AWS::AccountId}", properties("OrdersUserPoolDomain").path("Domain").asText());
        var branding = properties("OrdersManagedLoginBranding");
        assertEquals("OrdersUserPoolClient", branding.path("ClientId").asText());
        assertTrue(branding.path("UseCognitoProvidedValues").asBoolean());
        assertEquals("OrdersUserPoolDomain", resource("OrdersManagedLoginBranding").path("DependsOn").asText());
    }

    @Test void outputsProvidePostmanConfigurationWithoutSecrets() {
        var outputs = template.path("Outputs");
        for (String name : Set.of("CognitoUserPoolId", "CognitoAppClientId", "CognitoIssuerUrl",
                "CognitoAuthorizationEndpoint", "CognitoTokenEndpoint", "CognitoCallbackUrl", "CognitoScopes")) {
            assertTrue(outputs.has(name), "Missing output " + name);
        }
        assertFalse(outputs.toString().contains("ClientSecret"));
    }
}
