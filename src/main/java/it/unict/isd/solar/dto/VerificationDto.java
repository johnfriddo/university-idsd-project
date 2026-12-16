package it.unict.isd.solar.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Data Transfer Object (slide L5) with the result of the verification of a day on the blockchain.
 *
 * @param day          the day
 * @param status       {@code INTACT} (the readings give the root anchored on the blockchain), {@code ALTERED} (they
 *                     give another root), {@code PENDING} (a legitimate change waits to be anchored) or
 *                     {@code NOT_ANCHORED} (the day was never anchored)
 * @param computedRoot the Merkle root of the readings in the database now, null if the day has no readings
 * @param anchoredRoot the root in force on the blockchain, null if never anchored
 * @param anchoredAt   the time of the block that anchored it
 * @param version      how many versions the day has on the blockchain
 * @param txHash       the transaction that anchored the root known to the server, if confirmed
 * @param network      the Ethereum node, so the client can link Etherscan for Sepolia
 */
public record VerificationDto(
        LocalDate day,
        String status,
        String computedRoot,
        String anchoredRoot,
        Instant anchoredAt,
        int version,
        String txHash,
        String network) {
}
