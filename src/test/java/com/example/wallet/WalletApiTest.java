package com.example.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static com.example.wallet.model.Account.MAX_BALANCE;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:wallet-api-tests;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
class WalletApiTest {
    @Autowired
    private TestRestTemplate http;

    @Test
    void successfulTransferMovesExactPaise() {
        UUID from = createAccount();
        UUID to = createAccount();
        assertThat(deposit(from, 1000).getStatusCode()).isEqualTo(HttpStatus.OK);

        var result = transfer(from, to, 375);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody().path("from").path("balance").asLong()).isEqualTo(625);
        assertThat(result.getBody().path("to").path("balance").asLong()).isEqualTo(375);
        assertThat(balance(from)).isEqualTo(625);
        assertThat(balance(to)).isEqualTo(375);
    }

    @Test
    void insufficientFundsRefusesTransferWithoutChangingEitherBalance() {
        UUID from = createAccount();
        UUID to = createAccount();
        deposit(from, 100);
        deposit(to, 50);

        var result = transfer(from, to, 101);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(result.getBody().path("error").path("code").asText()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(balance(from)).isEqualTo(100);
        assertThat(balance(to)).isEqualTo(50);
    }

    @Test
    void concurrentTransfersCannotOverspendOrCreateMoney() throws Exception {
        UUID from = createAccount();
        UUID to = createAccount();
        deposit(from, 1000);
        var requests = new ArrayList<Callable<ResponseEntity<JsonNode>>>();
        for (int i = 0; i < 40; i++) {
            requests.add(() -> transfer(from, to, 75));
        }

        var results = concurrently(requests);

        assertThat(results.stream().filter(r -> r.getStatusCode() == HttpStatus.OK).count()).isEqualTo(13);
        assertThat(results.stream().filter(r -> r.getStatusCode() == HttpStatus.CONFLICT).count()).isEqualTo(27);
        assertThat(balance(from)).isEqualTo(25);
        assertThat(balance(to)).isEqualTo(975);
        assertThat(balance(from) + balance(to)).isEqualTo(1000);
    }

    @Test
    void oppositeDirectionTransfersCompleteWithoutDeadlockAndConserveMoney() throws Exception {
        UUID a = createAccount();
        UUID b = createAccount();
        deposit(a, 5000);
        deposit(b, 5000);
        var requests = new ArrayList<Callable<ResponseEntity<JsonNode>>>();
        for (int i = 0; i < 20; i++) {
            requests.add(() -> transfer(a, b, 75));
            requests.add(() -> transfer(b, a, 75));
        }

        assertThat(concurrently(requests)).allSatisfy(r -> assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        assertThat(balance(a)).isEqualTo(5000);
        assertThat(balance(b)).isEqualTo(5000);
    }

    @Test
    void concurrentDepositsDoNotLoseUpdates() throws Exception {
        UUID id = createAccount();
        var requests = new ArrayList<Callable<ResponseEntity<JsonNode>>>();
        for (int i = 0; i < 40; i++) {
            requests.add(() -> deposit(id, 25));
        }
        assertThat(concurrently(requests)).allSatisfy(r -> assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK));
        assertThat(balance(id)).isEqualTo(1000);
    }

    @Test
    void invalidAmountsAndMissingIdsAreRejected() {
        UUID from = createAccount();
        UUID to = createAccount();
        deposit(from, 100);
        // Raw JSON tests ensure Jackson does not silently coerce floats or strings into long values.
        for (String amount : new String[]{"0", "-1", "1.5", "1.0", "\"10\"", "null",
                "true", "9007199254740992", "9223372036854775808"}) {
            assertThat(post("/accounts/" + from + "/deposits", "{\"amount\":" + amount + "}")
                    .getStatusCode()).as("deposit amount %s", amount).isEqualTo(HttpStatus.BAD_REQUEST);
            String body = "{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to
                    + "\",\"amount\":" + amount + "}";
            assertThat(post("/transfers", body).getStatusCode())
                    .as("transfer amount %s", amount).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        assertThat(post("/transfers", Map.of("amount", 10)).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(post("/accounts/" + from + "/deposits", "{}").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(balance(from)).isEqualTo(100);
        assertThat(balance(to)).isZero();
    }

    @Test
    void missingAccountsAndSelfTransfersLeaveBalancesUnchanged() {
        UUID from = createAccount();
        deposit(from, 100);
        assertThat(transfer(from, from, 1).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(transfer(from, UUID.randomUUID(), 1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(transfer(UUID.randomUUID(), from, 1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(deposit(UUID.randomUUID(), 1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.getForEntity("/accounts/" + UUID.randomUUID(), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.getForEntity("/accounts/invalid-id", JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(balance(from)).isEqualTo(100);
    }

    @Test
    void overflowRefusesDepositAndTransferWithoutPartialDebit() {
        UUID from = createAccount();
        UUID to = createAccount();
        deposit(from, 100);
        assertThat(deposit(to, MAX_BALANCE).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deposit(to, 1).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        var result = transfer(from, to, 1);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(result.getBody().path("error").path("code").asText()).isEqualTo("BALANCE_LIMIT");
        assertThat(balance(from)).isEqualTo(100);
        assertThat(balance(to)).isEqualTo(MAX_BALANCE);
    }

    @Test
    void malformedBodiesAndUnsupportedRoutesReturnJsonClientErrors() {
        for (String body : new String[]{"{", "null", "[]"}) {
            assertThat(post("/transfers", body).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_PLAIN);
        assertThat(http.postForEntity("/transfers", new HttpEntity<>("{}", headers), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        var missing = http.getForEntity("/unknown", JsonNode.class);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody().path("error").path("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(http.getForEntity("/transfers", JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    }

    private UUID createAccount() {
        var result = post("/accounts", null);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(result.getBody().path("balance").asLong()).isZero();
        assertThat(result.getBody().path("unit").asText()).isEqualTo("paise");
        assertThat(result.getBody().path("currency").asText()).isEqualTo("INR");
        return UUID.fromString(result.getBody().path("id").asText());
    }

    private long balance(UUID id) {
        var result = http.getForEntity("/accounts/" + id, JsonNode.class);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        return result.getBody().path("balance").asLong();
    }

    private ResponseEntity<JsonNode> deposit(UUID id, long amount) {
        return post("/accounts/" + id + "/deposits", Map.of("amount", amount));
    }

    private ResponseEntity<JsonNode> transfer(UUID from, UUID to, long amount) {
        return post("/transfers", Map.of("fromAccountId", from, "toAccountId", to, "amount", amount));
    }

    private ResponseEntity<JsonNode> post(String path, Object body) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.postForEntity(path, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private java.util.List<ResponseEntity<JsonNode>> concurrently(
            java.util.List<Callable<ResponseEntity<JsonNode>>> requests) throws Exception {
        try (var executor = Executors.newFixedThreadPool(16)) {
            var futures = executor.invokeAll(requests, 30, TimeUnit.SECONDS);
            var results = new ArrayList<ResponseEntity<JsonNode>>();
            for (var future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
