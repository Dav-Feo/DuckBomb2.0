package it.stark.duckbomb;

/** Selection metadata for the standalone local game interface. */
public enum GameMode {
    STANDARD, ADVANCED, TRAINING;

    public static GameMode from(String value) {
        if (value != null) {
            for (GameMode mode : values()) if (mode.name().equals(value)) return mode;
        }
        return STANDARD;
    }
}
