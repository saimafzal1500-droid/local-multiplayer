package localmultiplayer.core;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Decides who may enter the host's world while it is shared. Accepting one friend replaces the
 * session ID's secret and turns away everyone else who was waiting on the old one.
 */
public final class HostGate {
    public enum Decision { ALLOWED, DENIED, WRONG_ID, ID_USED, NAME_TAKEN, WORLD_CLOSED, REPLACED }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final String hostName;
    private final Map<String, CompletableFuture<Decision>> requests = new LinkedHashMap<>();
    private final Map<String, String> rejoinKeys = new HashMap<>();
    private String secret = SessionId.newSecret();
    private boolean closed;

    public HostGate(String hostName) {
        this.hostName = hostName;
    }

    public static byte[] newNonce() {
        byte[] nonce = new byte[16];
        RANDOM.nextBytes(nonce);
        return nonce;
    }

    public synchronized String secret() {
        return secret;
    }

    /** Names waiting for the host's answer, oldest first. */
    public synchronized List<String> pending() {
        return new ArrayList<>(requests.keySet());
    }

    /** The result completes at once, or when the host answers the request. */
    public synchronized CompletableFuture<Decision> request(
            String name, byte[] nonce, byte[] answer, boolean nameOnline) {
        if (closed) {
            return done(Decision.WORLD_CLOSED);
        }
        if (name.equalsIgnoreCase(hostName)) {
            return done(Decision.NAME_TAKEN);
        }
        String rejoinKey = rejoinKeys.get(name);
        if (rejoinKey != null && Proof.matches(rejoinKey, nonce, name, answer)) {
            return done(Decision.ALLOWED);
        }
        if (!Proof.matches(secret, nonce, name, answer)) {
            return done(Decision.WRONG_ID);
        }
        // Players without a paid account can pick any name, so a name in use is never handed over.
        if (nameOnline) {
            return done(Decision.NAME_TAKEN);
        }
        CompletableFuture<Decision> request = new CompletableFuture<>();
        CompletableFuture<Decision> earlier = requests.put(name, request);
        if (earlier != null) {
            earlier.complete(Decision.REPLACED);
        }
        return request;
    }

    /** Drops a request whose sender is gone. Does nothing if that name has a newer request. */
    public synchronized void cancel(String name, CompletableFuture<Decision> request) {
        requests.remove(name, request);
    }

    /** Replaces the secret without letting anyone in, for a host who shared it by mistake. */
    public void renew() {
        List<CompletableFuture<Decision>> waiting;
        synchronized (this) {
            secret = SessionId.newSecret();
            waiting = drain();
        }
        waiting.forEach(f -> f.complete(Decision.ID_USED));
    }

    public void accept(String name) {
        List<CompletableFuture<Decision>> others;
        CompletableFuture<Decision> accepted;
        synchronized (this) {
            accepted = requests.remove(name);
            if (accepted == null) {
                return;
            }
            rejoinKeys.put(name, Proof.rejoinKey(secret, name));
            secret = SessionId.newSecret();
            others = drain();
        }
        accepted.complete(Decision.ALLOWED);
        others.forEach(f -> f.complete(Decision.ID_USED));
    }

    public void deny(String name) {
        CompletableFuture<Decision> request;
        synchronized (this) {
            request = requests.remove(name);
        }
        if (request != null) {
            request.complete(Decision.DENIED);
        }
    }

    /** Stops a player from using their earlier acceptance to come back. */
    public synchronized void forget(String name) {
        rejoinKeys.remove(name);
    }

    public void close() {
        List<CompletableFuture<Decision>> waiting;
        synchronized (this) {
            closed = true;
            rejoinKeys.clear();
            waiting = drain();
        }
        waiting.forEach(f -> f.complete(Decision.WORLD_CLOSED));
    }

    private List<CompletableFuture<Decision>> drain() {
        List<CompletableFuture<Decision>> all = new ArrayList<>(requests.values());
        requests.clear();
        return all;
    }

    private static CompletableFuture<Decision> done(Decision decision) {
        return CompletableFuture.completedFuture(decision);
    }
}
