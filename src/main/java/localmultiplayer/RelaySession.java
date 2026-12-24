package localmultiplayer;

import link.e4mc.QuiclimeSession;

/** Added to e4mc's session so a dropped relay connection can be started again. */
public interface RelaySession {
    QuiclimeSession localmultiplayer$copy();
}
