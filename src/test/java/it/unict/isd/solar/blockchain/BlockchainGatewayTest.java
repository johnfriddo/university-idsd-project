package it.unict.isd.solar.blockchain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.RawTransaction;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.http.HttpService;
import org.web3j.tuples.generated.Tuple3;
import org.web3j.tx.RawTransactionManager;
import org.web3j.tx.response.PollingTransactionReceiptProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * The gateway without a contract, with an unreachable node (Timeout and Circuit Breaker), and against a real
 * EnergyAnchor contract on Ganache. The Ganache tests run only when {@code SOLAR_GANACHE_URL} is set, so that
 * {@code ./mvnw verify} needs no Ethereum node:
 * <pre>
 * cd blockchain &amp;&amp; npm run compile &amp;&amp; npx ganache --wallet.deterministic --server.port 8545
 * SOLAR_GANACHE_URL=http://127.0.0.1:8545 ./mvnw test -Dtest=BlockchainGatewayTest
 * </pre>
 */
class BlockchainGatewayTest {

    // Public test keys of the first two deterministic Ganache accounts
    private static final String OWNER_KEY = "0x4f3edf983ac636a65a842ce7c78d9aa706d3b113bce9c46f30d7d21715b23b1d";
    private static final String STRANGER_KEY = "0x6cbed15c793ce57650b9877cf6fa156fbef513c4e6134f022a85b1ffdd59b2a1";
    private static final LocalDate DAY = LocalDate.of(2019, 6, 15);
    private static final String ROOT_A = "0x" + "a1".repeat(32);
    private static final String ROOT_B = "0x" + "b2".repeat(32);

    @Test
    void withoutAContractEveryCallAnswers503() {
        BlockchainGateway gateway = gateway("http://127.0.0.1:1", "", "");

        assertThat(gateway.isConfigured()).isFalse();
        assertThatThrownBy(() -> gateway.latestAnchor(DAY)).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(503)).hasMessageContaining("No EnergyAnchor");
        assertThatThrownBy(() -> gateway.anchor(Map.of(DAY, ROOT_A))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void afterRepeatedFailuresTheCircuitOpensAndTheNodeIsNoLongerCalled() {
        BlockchainGateway gateway = gateway("http://127.0.0.1:1", "0x" + "11".repeat(20), OWNER_KEY);

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> gateway.latestAnchor(DAY)).isInstanceOfSatisfying(ResponseStatusException.class,
                    e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        }

        assertThat(gateway.circuitBreakerState()).isEqualTo("OPEN");
        assertThatThrownBy(() -> gateway.latestAnchor(DAY)).hasMessageContaining("circuit breaker open");
        gateway.close();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SOLAR_GANACHE_URL", matches = "http.*")
    void anchorsDaysAndReadsBackTheVersionInForce() throws Exception {
        String url = System.getenv("SOLAR_GANACHE_URL");
        BlockchainGateway gateway = gateway(url, deployContract(url), OWNER_KEY);
        assertThat(gateway.latestAnchor(DAY)).isEmpty();

        String first = gateway.anchor(Map.of(DAY, ROOT_A));
        Map<LocalDate, String> roots = new LinkedHashMap<>();
        roots.put(DAY, ROOT_B);
        roots.put(DAY.plusDays(1), ROOT_A);
        String second = gateway.anchor(roots);

        assertThat(first).matches("0x[0-9a-f]{64}").isNotEqualTo(second);
        Optional<Tuple3<String, Instant, Integer>> latest = gateway.latestAnchor(DAY);
        assertThat(latest).isPresent();
        assertThat(latest.get().component1()).isEqualTo(ROOT_B);
        assertThat(latest.get().component3()).isEqualTo(2);
        assertThat(latest.get().component2()).isBetween(Instant.now().minus(Duration.ofHours(1)),
                Instant.now().plus(Duration.ofHours(1)));
        assertThat(gateway.anchor(Map.of(DAY, ROOT_B))).isNotNull();
        assertThat(gateway.latestAnchor(DAY).orElseThrow().component3()).isEqualTo(2);
        gateway.close();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SOLAR_GANACHE_URL", matches = "http.*")
    void anAccountNotAuthorizedByTheOwnerCannotAnchor() throws Exception {
        String url = System.getenv("SOLAR_GANACHE_URL");
        String contract = deployContract(url);

        assertThatThrownBy(() -> gateway(url, contract, STRANGER_KEY).anchor(Map.of(DAY, ROOT_A)))
                .hasMessageContaining("Not authorized!");
        assertThatThrownBy(() -> gateway(url, Credentials.create(STRANGER_KEY).getAddress(), OWNER_KEY)
                .latestAnchor(DAY)).hasMessageContaining("No EnergyAnchor contract at");
    }

    private static BlockchainGateway gateway(String url, String contract, String key) {
        return new BlockchainGateway(url, contract, key, Duration.ofSeconds(2), Duration.ofSeconds(20),
                Duration.ofSeconds(30));
    }

    /** Deploys a new EnergyAnchor contract with the first Ganache account, which becomes its owner. */
    private static String deployContract(String url) throws Exception {
        Web3j web3j = Web3j.build(new HttpService(url));
        try {
            Credentials owner = Credentials.create(OWNER_KEY);
            String bytecode = JsonMapper.builder().build()
                    .readTree(Path.of("blockchain/build/EnergyAnchor.json").toFile()).get("bytecode").asString();
            long chainId = web3j.ethChainId().send().getChainId().longValueExact();
            BigInteger nonce = web3j.ethGetTransactionCount(owner.getAddress(), DefaultBlockParameterName.PENDING)
                    .send().getTransactionCount();
            String hash = new RawTransactionManager(web3j, owner, chainId).signAndSend(RawTransaction
                    .createContractTransaction(nonce, web3j.ethGasPrice().send().getGasPrice(),
                            BigInteger.valueOf(3_000_000), BigInteger.ZERO, bytecode)).getTransactionHash();
            return new PollingTransactionReceiptProcessor(web3j, 200, 50).waitForTransactionReceipt(hash)
                    .getContractAddress();
        } finally {
            web3j.shutdown();
        }
    }
}
