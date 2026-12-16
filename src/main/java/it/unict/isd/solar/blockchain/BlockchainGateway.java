package it.unict.isd.solar.blockchain;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.io.IOException;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.DynamicArray;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.abi.datatypes.generated.Uint256;
import org.web3j.abi.datatypes.generated.Uint32;
import org.web3j.abi.datatypes.generated.Uint64;
import org.web3j.crypto.Credentials;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.core.methods.response.EthCall;
import org.web3j.protocol.core.methods.response.EthEstimateGas;
import org.web3j.protocol.core.methods.response.EthSendTransaction;
import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.protocol.exceptions.TransactionException;
import org.web3j.protocol.http.HttpService;
import org.web3j.tuples.generated.Tuple3;
import org.web3j.tx.RawTransactionManager;
import org.web3j.tx.response.PollingTransactionReceiptProcessor;
import org.web3j.utils.Numeric;

/**
 * Gateway towards the EnergyAnchor contract: the only part of the server that talks to the blockchain, through an
 * Ethereum node with web3j. The same code works with the local Ganache and with Sepolia: only the node address, the
 * key and the contract address change. Days travel as {@code uint32} in the form yyyymmdd (e.g. 20190615), so they
 * are readable on Etherscan too.
 *
 * <p>Keeping every interaction in one class makes it easy to protect them (slide L15: "inserire tutte le interazioni
 * in una singola classe rende più facile applicare il design pattern Circuit Breaker"). Each call is guarded with the
 * Resilience4j decorators composed as in slide L17: it runs on a dedicated thread, a TimeLimiter stops waiting for it
 * (Timeout), and a CircuitBreaker wraps the timed call.
 * <ul>
 *   <li><b>Timeout.</b> A call that does not answer in time is abandoned, so a slow node never blocks the server.
 *       Anchoring has a longer limit, because it waits for the transaction to be mined.</li>
 *   <li><b>Circuit Breaker.</b> When at least half of the recent calls fail, the circuit opens: for a while the
 *       blockchain is not called at all and every call fails at once; then a few trial calls are let through, and if
 *       they succeed the circuit closes again.</li>
 * </ul>
 * Every failure becomes a {@code 503 Service Unavailable}: the days stay PENDING and are retried later.
 */
@Component
public class BlockchainGateway implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BlockchainGateway.class);
    private static final Duration RECEIPT_POLLING = Duration.ofSeconds(1);

    private final String network;
    private final String contract;
    private final Web3j web3j;
    private final Credentials credentials;
    private final PollingTransactionReceiptProcessor receipts;
    private final CircuitBreaker circuitBreaker;
    private final TimeLimiter readTimeout;
    private final TimeLimiter anchorTimeout;
    private final ExecutorService calls =
            Executors.newFixedThreadPool(4, Thread.ofPlatform().name("blockchain-", 1).daemon().factory());
    private volatile RawTransactionManager transactions;

    /**
     * @param rpcUrl         the Ethereum node
     * @param contract       the address of the EnergyAnchor contract; blank if not deployed
     * @param privateKey     the key of an account authorized by the contract; blank if not configured
     * @param readTimeout    timeout of a read
     * @param anchorTimeout  timeout of an anchoring, mining included
     * @param circuitOpenFor how long the circuit stays open
     */
    @Autowired
    public BlockchainGateway(@Value("${solar.blockchain.rpc-url}") String rpcUrl,
            @Value("${solar.blockchain.contract-address:}") String contract,
            @Value("${solar.blockchain.private-key:}") String privateKey,
            @Value("${solar.blockchain.read-timeout:PT5S}") Duration readTimeout,
            @Value("${solar.blockchain.anchor-timeout:PT120S}") Duration anchorTimeout,
            @Value("${solar.blockchain.circuit-open-for:PT30S}") Duration circuitOpenFor) {
        this.network = rpcUrl;
        boolean configured = !contract.isBlank() && !privateKey.isBlank();
        this.contract = configured ? contract : null;
        this.web3j = configured ? Web3j.build(new HttpService(rpcUrl)) : null;
        this.credentials = configured ? Credentials.create(privateKey) : null;
        this.receipts = configured ? new PollingTransactionReceiptProcessor(web3j, RECEIPT_POLLING.toMillis(),
                (int) (anchorTimeout.toMillis() / RECEIPT_POLLING.toMillis())) : null;
        this.readTimeout = TimeLimiter.of(TimeLimiterConfig.custom().timeoutDuration(readTimeout).build());
        // a little longer than the receipt polling, so the polling gives up first with a clear message
        this.anchorTimeout = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(anchorTimeout.plusSeconds(5)).build());
        // the configuration of slide L17_Resilience4J
        this.circuitBreaker = CircuitBreaker.of("blockchain", CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .waitDurationInOpenState(circuitOpenFor)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .permittedNumberOfCallsInHalfOpenState(3)
                .build());
        circuitBreaker.getEventPublisher().onStateTransition(event ->
                log.warn("Blockchain circuit breaker: {}", event.getStateTransition()));
        if (configured) {
            log.info("Blockchain: contract {} on {}", contract, rpcUrl);
        } else {
            log.warn("No EnergyAnchor contract configured: the days stay PENDING until it is deployed "
                    + "(blockchain/, npm run deploy) and the server restarted");
        }
    }

    /** Whether a contract and an account are configured. */
    public boolean isConfigured() {
        return contract != null;
    }

    /** The address of the Ethereum node. */
    public String network() {
        return network;
    }

    /** CLOSED, OPEN or HALF_OPEN. */
    public String circuitBreakerState() {
        return circuitBreaker.getState().name();
    }

    /**
     * Anchors the roots of many days in one transaction and waits for it to be mined. Sending again the root already
     * in force for a day adds no version, so a retried anchoring is harmless.
     *
     * @param roots day → root (0x followed by 64 hexadecimal digits)
     * @return the hash of the transaction
     * @throws ResponseStatusException 503 if the blockchain cannot be reached or refuses the anchoring
     */
    public String anchor(Map<LocalDate, String> roots) {
        requireConfigured();
        if (roots.isEmpty()) {
            throw new IllegalArgumentException("Nothing to anchor");
        }
        Function function = new Function("anchorDays", List.of(
                new DynamicArray<>(Uint32.class, roots.keySet().stream().map(BlockchainGateway::day).toList()),
                new DynamicArray<>(Bytes32.class, roots.values().stream()
                        .map(root -> new Bytes32(Numeric.hexStringToByteArray(root))).toList())),
                List.of());
        return guarded(anchorTimeout, () -> send(FunctionEncoder.encode(function)));
    }

    /**
     * The version in force for a day on the blockchain: root, time of its block and number of versions; empty if the
     * day was never anchored.
     *
     * @throws ResponseStatusException 503 if the blockchain cannot be read
     */
    public Optional<Tuple3<String, Instant, Integer>> latestAnchor(LocalDate day) {
        requireConfigured();
        return guarded(readTimeout, () -> readLatestAnchor(day));
    }

    @Override
    public void close() {
        calls.shutdownNow();
        if (web3j != null) {
            web3j.shutdown();
        }
    }

    private String send(String data) {
        try {
            EthEstimateGas estimate = web3j.ethEstimateGas(Transaction.createFunctionCallTransaction(
                    credentials.getAddress(), null, null, null, contract, data)).send();
            if (estimate.hasError()) {
                throw unavailable("The contract refuses the anchoring: " + estimate.getError().getMessage(), null);
            }
            BigInteger gasLimit = estimate.getAmountUsed().multiply(BigInteger.valueOf(12)).divide(BigInteger.TEN);
            BigInteger gasPrice = web3j.ethGasPrice().send().getGasPrice();
            EthSendTransaction sent = transactions().sendTransaction(gasPrice, gasLimit, contract, data,
                    BigInteger.ZERO);
            if (sent.hasError()) {
                throw unavailable("Transaction refused: " + sent.getError().getMessage(), null);
            }
            TransactionReceipt receipt = receipts.waitForTransactionReceipt(sent.getTransactionHash());
            if (!receipt.isStatusOK()) {
                throw unavailable("Transaction " + receipt.getTransactionHash() + " failed", null);
            }
            return receipt.getTransactionHash();
        } catch (IOException | TransactionException e) {
            throw unavailable("Cannot anchor on " + network + ": " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("rawtypes")
    private Optional<Tuple3<String, Instant, Integer>> readLatestAnchor(LocalDate day) {
        Function function = new Function("latestAnchor", List.of(day(day)), List.of(
                new TypeReference<Bytes32>() { }, new TypeReference<Uint64>() { }, new TypeReference<Uint256>() { }));
        try {
            EthCall call = web3j.ethCall(Transaction.createEthCallTransaction(credentials.getAddress(), contract,
                    FunctionEncoder.encode(function)), DefaultBlockParameterName.LATEST).send();
            if (call.hasError() || call.isReverted()) {
                throw unavailable("Cannot read the anchors: " + call.getRevertReason(), null);
            }
            List<Type> values = FunctionReturnDecoder.decode(call.getValue(), function.getOutputParameters());
            if (values.size() != 3) {
                throw unavailable("No EnergyAnchor contract at " + contract + " on " + network, null);
            }
            int version = ((Uint256) values.get(2)).getValue().intValueExact();
            if (version == 0) {
                return Optional.empty();
            }
            return Optional.of(new Tuple3<>(Numeric.toHexString(((Bytes32) values.get(0)).getValue()),
                    Instant.ofEpochSecond(((Uint64) values.get(1)).getValue().longValueExact()), version));
        } catch (IOException e) {
            throw unavailable("Cannot read the anchors on " + network + ": " + e.getMessage(), e);
        }
    }

    /** Runs a call on its own thread, with a timeout, inside the circuit breaker. */
    private <T> T guarded(TimeLimiter timeLimiter, Supplier<T> operation) {
        Supplier<CompletableFuture<T>> onItsThread = () -> CompletableFuture.supplyAsync(operation, calls);
        Callable<T> timed = TimeLimiter.decorateFutureSupplier(timeLimiter, onItsThread);
        Callable<T> protectedCall = CircuitBreaker.decorateCallable(circuitBreaker, timed);
        try {
            return protectedCall.call();
        } catch (CallNotPermittedException e) {
            throw unavailable("The blockchain is not called for a while after repeated failures "
                    + "(circuit breaker open)", e);
        } catch (TimeoutException e) {
            throw unavailable("The blockchain did not answer within "
                    + timeLimiter.getTimeLimiterConfig().getTimeoutDuration().toMillis() + " ms", e);
        } catch (Exception e) {
            Throwable cause = (e instanceof ExecutionException || e instanceof CompletionException)
                    && e.getCause() != null ? e.getCause() : e;
            if (cause instanceof ResponseStatusException failure) {
                throw failure;
            }
            throw unavailable("Blockchain call failed: " + cause.getMessage(), cause);
        }
    }

    /** Signs with the chain id of the node, read once on first use (1337 for Ganache, 11155111 for Sepolia). */
    private RawTransactionManager transactions() throws IOException {
        if (transactions == null) {
            long chainId = web3j.ethChainId().send().getChainId().longValueExact();
            transactions = new RawTransactionManager(web3j, credentials, chainId);
        }
        return transactions;
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw unavailable("No EnergyAnchor contract configured", null);
        }
    }

    private static ResponseStatusException unavailable(String reason, Throwable cause) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, reason, cause);
    }

    private static Uint32 day(LocalDate day) {
        return new Uint32(day.getYear() * 10_000L + day.getMonthValue() * 100L + day.getDayOfMonth());
    }
}
