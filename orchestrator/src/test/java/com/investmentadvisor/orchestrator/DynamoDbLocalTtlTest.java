package com.investmentadvisor.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/**
 * STK-5 item 3: a DynamoDB item with a numeric {@code ttl} attribute and generic keys is written and read back on
 * DynamoDB Local (Testcontainers). Runs only with {@code -PintegrationTest} (needs Docker). DynamoDB Local does not
 * expire items, so the test never waits for deletion; readers must treat {@code ttl < now} as missing (DAT-4).
 */
@Tag("integration")
@Tag("REQ-STK-5")
@Tag("REQ-DAT-1")
@Tag("REQ-DAT-4")
// DynamoDB Local 3.x rejects access keys with non-alphanumeric characters, so the fake key has none.
class DynamoDbLocalTtlTest {

    @Test
    void anItemWithATtlAttributeRoundTrips() {
        var image = DockerImageName.parse(System.getProperty("dynamodb.local.image"));
        try (var container = new GenericContainer<>(image).withExposedPorts(8000)
                .withCommand("-jar", "DynamoDBLocal.jar", "-inMemory", "-sharedDb")) {
            container.start();
            var endpoint = URI.create("http://" + container.getHost() + ":" + container.getMappedPort(8000));
            try (var dynamo = DynamoDbClient.builder()
                    .endpointOverride(endpoint)
                    .region(Region.US_EAST_1)
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("fakeAccessKey", "fakeSecretKey")))
                    .build()) {
                dynamo.createTable(CreateTableRequest.builder()
                        .tableName("Spike")
                        .billingMode(BillingMode.PAY_PER_REQUEST)
                        .attributeDefinitions(
                                AttributeDefinition.builder().attributeName("pk").attributeType(ScalarAttributeType.S).build(),
                                AttributeDefinition.builder().attributeName("sk").attributeType(ScalarAttributeType.S).build())
                        .keySchema(
                                KeySchemaElement.builder().attributeName("pk").keyType(KeyType.HASH).build(),
                                KeySchemaElement.builder().attributeName("sk").keyType(KeyType.RANGE).build())
                        .build());

                long ttl = Instant.now().getEpochSecond() + 1800;
                dynamo.putItem(PutItemRequest.builder().tableName("Spike").item(Map.of(
                        "pk", AttributeValue.fromS("SESSION#session-0001"),
                        "sk", AttributeValue.fromS("META"),
                        "schemaVersion", AttributeValue.fromN("1"),
                        "ttl", AttributeValue.fromN(Long.toString(ttl)))).build());

                var item = dynamo.getItem(GetItemRequest.builder().tableName("Spike").key(Map.of(
                        "pk", AttributeValue.fromS("SESSION#session-0001"),
                        "sk", AttributeValue.fromS("META"))).build()).item();

                assertThat(Long.parseLong(item.get("ttl").n())).isEqualTo(ttl);
                assertThat(item.get("schemaVersion").n()).isEqualTo("1");
            }
        }
    }
}
