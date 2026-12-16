package it.unict.isd.solar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import it.unict.isd.solar.TestData;
import it.unict.isd.solar.blockchain.BlockchainGateway;
import it.unict.isd.solar.domain.Reading;
import it.unict.isd.solar.dto.VerificationDto;
import it.unict.isd.solar.repository.SolarRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.crypto.Hash;
import org.web3j.tuples.generated.Tuple3;
import org.web3j.utils.Numeric;

/**
 * Merkle root, recording, sending and verification of the days, with the blockchain replaced by a Mockito mock. The
 * expected hashes were computed independently with web3.js ({@code Web3.utils.keccak256}).
 */
@SpringBootTest
class AnchorServiceTest {

    private static final LocalDate JUNE_4 = LocalDate.of(2017, 6, 4);

    @MockitoBean
    private BlockchainGateway gateway;

    @Autowired
    private AnchorService anchors;

    @Autowired
    private ReadingService readings;

    @Autowired
    private AnalysisService analyses;

    @Autowired
    private SolarRepository repository;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void loadSample() {
        TestData.reset(jdbc, readings, analyses);
        when(gateway.isConfigured()).thenReturn(true);
        when(gateway.network()).thenReturn("http://127.0.0.1:8545");
    }

    // ---------------------------------------------------------------- Merkle tree

    @Test
    void theLeafIsTheKeccakHashOfTheCanonicalText() {
        Reading reading = new Reading(null, LocalDateTime.of(2017, 6, 4, 10, 0), 957, 48.3, 16.6, true, 5, 0);

        assertThat(reading.canonicalText())
                .isEqualTo("2017-06-04T10:00|energyWh=957|ghi=48.3|temperature=16.6|isSun=1|weatherType=5");
        assertThat(Numeric.toHexString(AnchorService.leaf(reading)))
                .isEqualTo("0xcab7a58fcb897c48fdcf99b62043180c229c81e3282da64b8168026f9a2a15de");
    }

    @Test
    void computesTheRootLevelByLevelPairingTheLastNodeWithItselfWhenOdd() {
        assertThat(root("a")).isEqualTo("0x3ac225168df54212a25c1c01fd35bebfea408fdac2e31ddd6f80a4bbf9a5f1cb");
        assertThat(root("a", "b")).isEqualTo("0x805b21d846b189efaeb0377d6bb0d201b3872a363e607c25088f025b0c6ae1f8");
        assertThat(root("a", "b", "c"))
                .isEqualTo("0x905b17edcf8b6fb1415b32cdbab3e02c2c93f80a345de80ea2bbf9feba9f5a55");
        assertThat(root("b", "a")).isNotEqualTo(root("a", "b"));
        assertThatThrownBy(() -> AnchorService.merkleRoot(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------- recording and sending

    @Test
    void recordsEveryDayOnceAndSendsThePendingRootsInOneTransaction() {
        assertThat(anchors.recordMissingDays()).isEqualTo(3);
        assertThat(anchors.recordMissingDays()).isZero();
        when(gateway.anchor(any())).thenReturn("0x" + "ab".repeat(32));

        assertThat(anchors.sendPending()).isEqualTo(3);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<LocalDate, String>> sent = ArgumentCaptor.forClass(Map.class);
        verify(gateway).anchor(sent.capture());
        assertThat(sent.getValue()).containsOnlyKeys(LocalDate.of(2017, 6, 1), LocalDate.of(2017, 6, 2), JUNE_4);
        assertThat(sent.getValue().get(JUNE_4)).isEqualTo(AnchorService.rootOf(readings.readingsOf(JUNE_4)));
        assertThat(repository.countPendingRoots()).isZero();
        assertThat(repository.findTxHash(JUNE_4)).contains("0x" + "ab".repeat(32));
    }

    @Test
    void theRootsStayPendingWhileTheBlockchainIsUnavailable() {
        anchors.recordMissingDays();
        when(gateway.anchor(any())).thenThrow(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "circuit breaker open"));

        assertThat(anchors.sendPending()).isZero();
        assertThat(repository.countPendingRoots()).isEqualTo(3);
    }

    @Test
    void sendsNothingWithoutAContract() {
        anchors.recordMissingDays();
        when(gateway.isConfigured()).thenReturn(false);

        assertThat(anchors.sendPending()).isZero();
        verify(gateway, never()).anchor(any());
    }

    // ---------------------------------------------------------------- verification

    @Test
    void aDayIsIntactWhenItsReadingsGiveTheAnchoredRoot() {
        anchorTheSample();

        VerificationDto result = anchors.verify(JUNE_4);

        assertThat(result.status()).isEqualTo(AnchorService.INTACT);
        assertThat(result.computedRoot()).isEqualTo(result.anchoredRoot());
        assertThat(result.version()).isEqualTo(1);
        assertThat(result.txHash()).isEqualTo("0x" + "ab".repeat(32));
    }

    @Test
    void aReadingChangedDirectlyInTheDatabaseIsReportedAsAltered() {
        anchorTheSample();
        jdbc.sql("UPDATE reading SET energy_wh = 9999 WHERE reading_time = ?")
                .param(LocalDateTime.of(2017, 6, 4, 10, 15)).update();

        VerificationDto result = anchors.verify(JUNE_4);

        assertThat(result.status()).isEqualTo(AnchorService.ALTERED);
        assertThat(result.computedRoot()).isNotEqualTo(result.anchoredRoot());
    }

    @Test
    void aCorrectionMadeThroughTheServerIsPendingUntilAnchored() {
        anchorTheSample();
        // the blockchain is down, so the background sending started by the write leaves the root pending
        when(gateway.anchor(any())).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "down"));
        Reading reading = readings.readingsOf(JUNE_4).getFirst();
        readings.correct("admin", "c1", reading.getId(), new Reading(null, reading.getTime(), 1000, reading.getGhi(),
                reading.getTemperature(), reading.isSun(), reading.getWeatherType(), 0));

        assertThat(anchors.verify(JUNE_4).status()).isEqualTo(AnchorService.PENDING);
    }

    @Test
    void aDayNeverAnchoredIsReportedAsSuch() {
        when(gateway.latestAnchor(any())).thenReturn(Optional.empty());

        assertThat(anchors.verify(LocalDate.of(2017, 6, 3)).status()).isEqualTo(AnchorService.NOT_ANCHORED);
        anchors.recordMissingDays();
        assertThat(anchors.verify(JUNE_4).status()).isEqualTo(AnchorService.PENDING);
    }

    /** Records and confirms the sample, and makes the mock answer with the roots it received. */
    private void anchorTheSample() {
        anchors.recordMissingDays();
        when(gateway.anchor(any())).thenReturn("0x" + "ab".repeat(32));
        anchors.sendPending();
        String root = AnchorService.rootOf(readings.readingsOf(JUNE_4));
        when(gateway.latestAnchor(JUNE_4)).thenReturn(Optional.of(new Tuple3<>(root, Instant.now(), 1)));
    }

    private static String root(String... texts) {
        List<byte[]> leaves = java.util.Arrays.stream(texts)
                .map(text -> Hash.sha3(text.getBytes(StandardCharsets.UTF_8))).toList();
        return Numeric.toHexString(AnchorService.merkleRoot(leaves));
    }
}
