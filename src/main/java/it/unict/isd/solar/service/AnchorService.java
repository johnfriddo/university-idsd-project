package it.unict.isd.solar.service;

import it.unict.isd.solar.blockchain.BlockchainGateway;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.dto.VerificationDto;
import it.unict.isd.solar.repository.SolarRepository;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.crypto.Hash;
import org.web3j.tuples.generated.Tuple3;
import org.web3j.utils.Numeric;

/**
 * Certification of the days on the blockchain.
 *
 * <ul>
 *   <li><b>Merkle root.</b> Each reading of a day gives a leaf, the Keccak-256 hash of its canonical text
 *       ({@link Reading#canonicalText()}). Pairs of nodes are hashed together level by level until one node is left,
 *       the root; with an odd number of nodes the last one is paired with itself. Changing any reading changes the
 *       root, so the root alone certifies the whole day.</li>
 *   <li><b>Recording.</b> The root of every day is saved as PENDING: after the import for all the days, and after
 *       every write, in the same transaction as the write.</li>
 *   <li><b>Sending.</b> The PENDING roots are sent to the contract, many days per transaction, and become CONFIRMED
 *       when the transaction is mined. Sending runs in the background after each write and is retried periodically,
 *       so a day that could not be sent because the blockchain was unreachable is sent later (slide L15: "si dovrebbe
 *       accodare l'operazione e riprovare dopo"). The network is never called inside a database transaction.</li>
 *   <li><b>Verification.</b> The root recomputed from the readings in the database is compared with the one in
 *       force on the blockchain.</li>
 * </ul>
 */
@Service
public class AnchorService {

    public static final String INTACT = "INTACT";
    public static final String ALTERED = "ALTERED";
    public static final String PENDING = "PENDING";
    public static final String NOT_ANCHORED = "NOT_ANCHORED";

    private static final Logger log = LoggerFactory.getLogger(AnchorService.class);

    private final SolarRepository repository;
    private final BlockchainGateway gateway;
    private final int batchSize;
    /** One sending at a time, so a root is never sent twice in parallel. */
    private final ReentrantLock sending = new ReentrantLock();
    private final ExecutorService sender =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("anchor-sender").daemon().factory());

    public AnchorService(SolarRepository repository, BlockchainGateway gateway,
            @Value("${solar.blockchain.batch-size:100}") int batchSize) {
        this.repository = repository;
        this.gateway = gateway;
        this.batchSize = batchSize;
    }

    // ---------------------------------------------------------------- Merkle tree

    /** The leaf of a reading: the Keccak-256 hash of its canonical text. */
    static byte[] leaf(Reading reading) {
        return Hash.sha3(reading.canonicalText().getBytes(StandardCharsets.UTF_8));
    }

    /** The root of the leaves, in their order. */
    static byte[] merkleRoot(List<byte[]> leaves) {
        if (leaves.isEmpty()) {
            throw new IllegalArgumentException("A Merkle tree needs at least one leaf");
        }
        List<byte[]> level = leaves;
        while (level.size() > 1) {
            List<byte[]> parents = new ArrayList<>((level.size() + 1) / 2);
            for (int i = 0; i < level.size(); i += 2) {
                byte[] left = level.get(i);
                byte[] right = i + 1 < level.size() ? level.get(i + 1) : left;
                byte[] pair = Arrays.copyOf(left, left.length + right.length);
                System.arraycopy(right, 0, pair, left.length, right.length);
                parents.add(Hash.sha3(pair));
            }
            level = parents;
        }
        return level.getFirst();
    }

    /** The root of the readings of a day ordered by time, as 0x followed by 64 hexadecimal digits. */
    public static String rootOf(List<Reading> readings) {
        return Numeric.toHexString(merkleRoot(readings.stream().map(AnchorService::leaf).toList()));
    }

    // ---------------------------------------------------------------- recording

    /**
     * Saves the root of the current readings of a day as PENDING, unless it is already the recorded one. Runs in the
     * caller's transaction; the caller starts the sending once that transaction is committed.
     */
    public void recordDay(LocalDate day) {
        List<Reading> readings = repository.findReadingsOf(day);
        if (readings.isEmpty()) {
            return;
        }
        String root = rootOf(readings);
        if (!repository.findDayRoot(day).map(root::equals).orElse(false)) {
            repository.saveDayRoot(day, root);
        }
    }

    /**
     * Saves the root of every day that has readings but no root yet, as after the first import.
     *
     * @return the number of days recorded
     */
    public int recordMissingDays() {
        Set<LocalDate> recorded = repository.findRecordedDays();
        Map<LocalDate, List<Reading>> byDay = repository.findAllReadings().stream()
                .filter(reading -> !recorded.contains(reading.getDate()))
                .collect(Collectors.groupingBy(Reading::getDate, TreeMap::new, Collectors.toList()));
        Map<LocalDate, String> roots = new LinkedHashMap<>();
        byDay.forEach((day, readings) -> roots.put(day, rootOf(readings)));
        if (!roots.isEmpty()) {
            repository.insertDayRoots(roots);
            log.info("Recorded {} days to anchor on the blockchain", roots.size());
        }
        return roots.size();
    }

    // ---------------------------------------------------------------- sending

    /** Starts sending the PENDING roots on the background thread. */
    public void sendInBackground() {
        sender.execute(this::sendPending);
    }

    /**
     * Sends the PENDING roots to the blockchain, {@code batchSize} days per transaction, until none is left or the
     * blockchain fails; the days not sent stay PENDING for the next attempt.
     *
     * @return the number of days confirmed
     */
    public int sendPending() {
        if (!gateway.isConfigured()) {
            return 0;
        }
        sending.lock();
        try {
            int confirmed = 0;
            Map<LocalDate, String> batch;
            while (!(batch = repository.findPendingRoots(batchSize)).isEmpty()) {
                String txHash;
                try {
                    txHash = gateway.anchor(batch);
                } catch (ResponseStatusException e) {
                    log.warn("{} days stay pending: {}", repository.countPendingRoots(), e.getReason());
                    return confirmed;
                }
                batch.forEach((day, root) -> repository.confirmRoot(day, root, txHash));
                confirmed += batch.size();
                log.info("Anchored {} days in transaction {}", batch.size(), txHash);
            }
            return confirmed;
        } finally {
            sending.unlock();
        }
    }

    /** Retries the days left PENDING, for instance while the blockchain was unreachable. */
    @Scheduled(fixedDelayString = "${solar.blockchain.retry-interval:PT30S}",
            initialDelayString = "${solar.blockchain.retry-interval:PT30S}")
    public void retryPending() {
        sendPending();
    }

    @PreDestroy
    void stopSending() {
        sender.shutdownNow();
    }

    // ---------------------------------------------------------------- verification

    /**
     * Compares the readings of a day with the root in force on the blockchain.
     *
     * @throws ResponseStatusException 503 if the blockchain cannot be read
     */
    public VerificationDto verify(LocalDate day) {
        Optional<Tuple3<String, Instant, Integer>> onChain = gateway.latestAnchor(day);
        List<Reading> readings = repository.findReadingsOf(day);
        String computed = readings.isEmpty() ? null : rootOf(readings);
        boolean pendingMatches = computed != null
                && repository.findPendingRoot(day).map(computed::equals).orElse(false);
        String status;
        if (onChain.isEmpty()) {
            status = pendingMatches ? PENDING : NOT_ANCHORED;
        } else if (onChain.get().component1().equals(computed)) {
            status = INTACT;
        } else {
            status = pendingMatches ? PENDING : ALTERED;
        }
        return new VerificationDto(day, status, computed,
                onChain.map(Tuple3::component1).orElse(null),
                onChain.map(Tuple3::component2).orElse(null),
                onChain.map(Tuple3::component3).orElse(0),
                repository.findTxHash(day).orElse(null),
                gateway.network());
    }
}
