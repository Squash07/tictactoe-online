package tictactoe.client;

/** One entry of the online list shown in the lobby. */
public final class OnlineUser {
    private final String name;
    private final boolean playing;

    public OnlineUser(String name, boolean playing) {
        this.name = name;
        this.playing = playing;
    }

    public String getName() { return name; }
    public boolean isPlaying() { return playing; }

    @Override
    public String toString() {
        return playing ? name + "  (playing)" : name;
    }
}
