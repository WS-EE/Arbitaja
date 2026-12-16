package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import lombok.Builder;
import lombok.Getter;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A scoring agent registered for one competition (spec 0023): a program in the competition network that
 * fetches its checks and reports outcomes with its own agent key, as its script account.
 */
@Getter
@Builder(toBuilder = true)
public class ScoringAgent {

    public static final int DEFAULT_ROUND_INTERVAL_SECONDS = 120;
    public static final int MIN_ROUND_INTERVAL_SECONDS = 30;
    public static final int DEFAULT_CONCURRENCY = 8;
    public static final int MAX_CONCURRENCY = 64;
    /** The Server Built-in Agent's name (spec 0042); other names can't hold a space, so none can take it. */
    public static final String BUILTIN_NAME = "Server Built-in Agent";
    /** The built-in agent's account is agent-<competition id>-builtin, so no other agent may be named this. */
    public static final String RESERVED_NAME = "builtin";
    /** Part of the account name {@code agent-<competition id>-<name>}, so it follows the username rule. */
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0,39}");

    private Integer id;
    private Integer competitionId;
    private String name;
    private Integer userId;
    private String username;
    private boolean enabled;
    @Builder.Default
    private List<String> allowedAddresses = List.of();
    private int roundIntervalSeconds;
    private int concurrency;
    private Instant lastSeenAt;
    private String agentVersion;
    private Instant createdAt;
    /**
     * The competition's default agent (spec 0030): exactly one per competition that has agents other than the
     * built-in one (decisions/0038.*).
     */
    private boolean defaultAgent;
    /** The Server Built-in Agent (spec 0042, decisions/0037.*): one per competition, managed by the backend. */
    private boolean builtin;

    public static void validateName(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new ValidationException("name: 1 to 40 lowercase letters, digits, '-' or '_', starting with a letter or digit");
        }
    }

    /** Refuses settings the agent can't run with; CIDR ranges must parse. */
    public void validate() {
        if (builtin) {
            if (!allowedAddresses.isEmpty()) {
                throw new ValidationException("allowed_addresses: the built-in agent reaches Arbitaja inside the server");
            }
        } else {
            validateName(name);
        }
        if (roundIntervalSeconds < MIN_ROUND_INTERVAL_SECONDS) {
            throw new ValidationException("round_interval_seconds: must be at least " + MIN_ROUND_INTERVAL_SECONDS);
        }
        if (concurrency < 1 || concurrency > MAX_CONCURRENCY) {
            throw new ValidationException("concurrency: must be between 1 and " + MAX_CONCURRENCY);
        }
        for (String range : allowedAddresses) {
            parseRange(range);
        }
    }

    /** With no allowed addresses every address is allowed; otherwise the client address must be in a range. */
    public boolean allowsAddress(String clientAddress) {
        if (allowedAddresses.isEmpty()) {
            return true;
        }
        // getByName(null) is the loopback address, and a name would be looked up in DNS: only literal addresses.
        if (clientAddress == null || clientAddress.isBlank() || !clientAddress.matches("[0-9a-fA-F:.]+")) {
            return false;
        }
        try {
            byte[] client = InetAddress.getByName(clientAddress).getAddress();
            return allowedAddresses.stream().anyMatch(range -> parseRange(range).contains(client));
        } catch (UnknownHostException | RuntimeException e) {
            return false;
        }
    }

    private record Range(byte[] network, int prefix) {

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int bits = address.length * 8;
            BigInteger mask = prefix == 0 ? BigInteger.ZERO
                : BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE).shiftRight(bits - prefix).shiftLeft(bits - prefix);
            return new BigInteger(1, address).and(mask).equals(new BigInteger(1, network).and(mask));
        }
    }

    /** {@code 10.0.0.0/8}, {@code 192.168.1.5} (one address), or IPv6 such as {@code fd00::/8}. Literal addresses only. */
    private static Range parseRange(String range) {
        String trimmed = range == null ? "" : range.trim();
        String[] parts = trimmed.split("/", 2);
        if (parts[0].isEmpty() || !parts[0].matches("[0-9a-fA-F:.]+")) {
            throw new ValidationException("allowed_addresses: '" + range + "' is not an IP address or CIDR range");
        }
        try {
            byte[] network = InetAddress.getByName(parts[0]).getAddress();
            int prefix = parts.length == 2 ? Integer.parseInt(parts[1]) : network.length * 8;
            if (prefix < 0 || prefix > network.length * 8) {
                throw new ValidationException("allowed_addresses: '" + range + "' has a prefix out of range");
            }
            return new Range(network, prefix);
        } catch (UnknownHostException | NumberFormatException e) {
            throw new ValidationException("allowed_addresses: '" + range + "' is not an IP address or CIDR range");
        }
    }
}
