package localmultiplayer.core;

import static localmultiplayer.core.HostGate.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class HostGateTest {
    private final HostGate gate = new HostGate("Bro");

    private CompletableFuture<HostGate.Decision> ask(String name, String key) {
        byte[] nonce = HostGate.newNonce();
        return gate.request(name, nonce, Proof.answer(key, nonce, name), false);
    }

    @Test void acceptedFriendEntersAndIdResets() {
        String secret = gate.secret();
        var request = ask("Ali", secret);
        assertFalse(request.isDone());
        assertEquals(List.of("Ali"), gate.pending());
        gate.accept("Ali");
        assertEquals(ALLOWED, request.join());
        assertNotEquals(secret, gate.secret());
        assertEquals(WRONG_ID, ask("Hamza", secret).join());
    }

    @Test void othersWaitingOnTheSameIdAreTurnedAway() {
        var ali = ask("Ali", gate.secret());
        var hamza = ask("Hamza", gate.secret());
        gate.accept("Ali");
        assertEquals(ALLOWED, ali.join());
        assertEquals(ID_USED, hamza.join());
        assertTrue(gate.pending().isEmpty());
    }

    @Test void acceptedFriendCanReconnectButNobodyElseCanUseTheirName() {
        String secret = gate.secret();
        ask("Ali", secret);
        gate.accept("Ali");
        assertEquals(ALLOWED, ask("Ali", Proof.rejoinKey(secret, "Ali")).join());
        assertEquals(WRONG_ID, ask("Ali", "guess").join());
        assertEquals(WRONG_ID, ask("Hamza", Proof.rejoinKey(secret, "Ali")).join());
        gate.forget("Ali");
        assertEquals(WRONG_ID, ask("Ali", Proof.rejoinKey(secret, "Ali")).join());
    }

    @Test void answerCannotBeReusedForAnotherNonce() {
        byte[] first = HostGate.newNonce();
        byte[] answer = Proof.answer(gate.secret(), first, "Ali");
        assertEquals(WRONG_ID, gate.request("Ali", HostGate.newNonce(), answer, false).join());
    }

    @Test void takenNamesDeniedAndClosed() {
        assertEquals(NAME_TAKEN, ask("bro", gate.secret()).join());
        byte[] nonce = HostGate.newNonce();
        assertEquals(NAME_TAKEN,
                gate.request("Ali", nonce, Proof.answer(gate.secret(), nonce, "Ali"), true).join());
        String secret = gate.secret();
        var denied = ask("Ali", secret);
        gate.deny("Ali");
        assertEquals(DENIED, denied.join());
        assertEquals(secret, gate.secret());
        var waiting = ask("Ali", secret);
        gate.close();
        assertEquals(WORLD_CLOSED, waiting.join());
        assertEquals(WORLD_CLOSED, ask("Ali", secret).join());
    }

    @Test void idRoundTrip() {
        for (String address : List.of("some-name.e4mc.link", "some-name.sg.e4mc.link", "127.0.0.1:25565")) {
            SessionId id = new SessionId(address, SessionId.newSecret());
            assertEquals(id, SessionId.decode("Join me!  " + id.encode() + "\n").orElseThrow());
        }
        for (String bad : List.of("", "hello", "LM-short@x", "LM-AAAAAAAAAAAAAAAA@bad address")) {
            assertTrue(SessionId.decode(bad).isEmpty(), bad);
        }
    }

    @Test void newerRequestReplacesTheOldOneAndCancelOnlyDropsItsOwn() {
        var first = ask("Ali", gate.secret());
        var second = ask("Ali", gate.secret());
        assertEquals(REPLACED, first.join());
        gate.cancel("Ali", first);
        assertEquals(List.of("Ali"), gate.pending());
        gate.cancel("Ali", second);
        assertTrue(gate.pending().isEmpty());
        gate.accept("Ali");
        assertFalse(second.isDone());
    }

    @Test void renewStopsTheOldId() {
        String secret = gate.secret();
        var waiting = ask("Ali", secret);
        gate.renew();
        assertEquals(ID_USED, waiting.join());
        assertEquals(WRONG_ID, ask("Ali", secret).join());
    }
}
