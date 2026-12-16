// SPDX-License-Identifier: MIT
pragma solidity ^0.8.0;

/**
 * Registry of the daily fingerprints of a solar plant's readings.
 *
 * For every day the server computes the root of a Merkle tree whose leaves are the hashes of the day's readings,
 * and anchors it here with the time of the block that records it. A day can be anchored again after a legitimate
 * correction: every anchoring becomes a new version and the previous ones stay readable, so the history of the
 * day is public. Anyone can read the roots; only authorized accounts can write them.
 *
 * Design patterns (slides Solidity2):
 * - Owner: the deployer is the owner and is the only one who can manage the contract;
 * - Authorization: the owner decides which accounts (for instance the server's) may anchor days.
 */
contract EnergyAnchor {

    struct Anchor {
        bytes32 root;
        uint64 anchoredAt; // block.timestamp of the anchoring, distinct from the certified day
    }

    address private _owner;
    mapping(address => bool) private _authorized;
    // day written as yyyymmdd (e.g. 20190615) => versions, the first one at index 0
    mapping(uint32 => Anchor[]) private _anchors;

    event DayAnchored(uint32 indexed day, uint256 version, bytes32 root, uint64 anchoredAt);
    event AuthorizationChanged(address indexed account, bool authorized);
    event OwnerChanged(address indexed previousOwner, address indexed newOwner);

    modifier onlyOwner() {
        require(msg.sender == _owner, "Not owner!");
        _;
    }

    modifier onlyAuthorized() {
        require(_authorized[msg.sender], "Not authorized!");
        _;
    }

    constructor() {
        _owner = msg.sender;
        _authorized[msg.sender] = true;
        emit OwnerChanged(address(0), msg.sender);
        emit AuthorizationChanged(msg.sender, true);
    }

    // ------------------------------------------------------------------ Owner

    function getOwner() external view returns (address) {
        return _owner;
    }

    function changeOwner(address newOwner) external onlyOwner {
        require(newOwner != address(0), "Invalid owner");
        emit OwnerChanged(_owner, newOwner);
        _owner = newOwner;
    }

    // ------------------------------------------------------------------ Authorization

    function setAuthorization(address account, bool authorized) external onlyOwner {
        _authorized[account] = authorized;
        emit AuthorizationChanged(account, authorized);
    }

    function isAuthorized(address account) external view returns (bool) {
        return _authorized[account];
    }

    // ------------------------------------------------------------------ anchoring

    /** Anchors the root of a day. Sending again the root already in force changes nothing. */
    function anchorDay(uint32 day, bytes32 root) external onlyAuthorized {
        _anchor(day, root);
    }

    /** Anchors many days in one transaction, used for the initial anchoring of the whole dataset. */
    function anchorDays(uint32[] calldata dayList, bytes32[] calldata roots) external onlyAuthorized {
        require(dayList.length == roots.length, "Lengths differ");
        for (uint256 i = 0; i < dayList.length; i++) {
            _anchor(dayList[i], roots[i]);
        }
    }

    /** The version in force for a day: root, time of anchoring and version number (all zero if never anchored). */
    function latestAnchor(uint32 day) external view returns (bytes32 root, uint64 anchoredAt, uint256 version) {
        Anchor[] storage versions = _anchors[day];
        if (versions.length == 0) {
            return (bytes32(0), 0, 0);
        }
        Anchor storage latest = versions[versions.length - 1];
        return (latest.root, latest.anchoredAt, versions.length);
    }

    /** Every version of a day, oldest first: version i + 1 has roots[i] and anchoredAt[i]. */
    function history(uint32 day) external view returns (bytes32[] memory roots, uint64[] memory anchoredAt) {
        Anchor[] storage versions = _anchors[day];
        roots = new bytes32[](versions.length);
        anchoredAt = new uint64[](versions.length);
        for (uint256 i = 0; i < versions.length; i++) {
            roots[i] = versions[i].root;
            anchoredAt[i] = versions[i].anchoredAt;
        }
    }

    function _anchor(uint32 day, bytes32 root) private {
        require(day != 0, "Invalid day");
        require(root != bytes32(0), "Invalid root");
        Anchor[] storage versions = _anchors[day];
        // A retry of an anchoring that was already mined must not create a second, identical version
        if (versions.length > 0 && versions[versions.length - 1].root == root) {
            return;
        }
        versions.push(Anchor(root, uint64(block.timestamp)));
        emit DayAnchored(day, versions.length, root, uint64(block.timestamp));
    }
}
