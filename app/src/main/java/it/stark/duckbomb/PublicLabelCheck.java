package it.stark.duckbomb;

/** Comparison of a public display label only. No session state or device control. */
final class PublicLabelCheck {
    private PublicLabelCheck() {}
    static boolean valid(String label) {
        return label != null && label.matches("[A-Z0-9]{6}");
    }
    static boolean matches(String label, String entered) {
        return valid(label) && valid(entered) && label.equals(entered);
    }
}
