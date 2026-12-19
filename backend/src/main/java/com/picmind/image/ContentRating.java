package com.picmind.image;

/** Content classification is independent of whether a publication passed review. */
public final class ContentRating {
    public static final String GENERAL = "GENERAL";
    public static final String RESTRICTED = "RESTRICTED";

    private ContentRating() { }

    public static boolean isKnown(String rating) {
        return GENERAL.equals(rating) || RESTRICTED.equals(rating);
    }

    public static boolean canView(String rating, boolean showRestricted) {
        return GENERAL.equals(rating) || (showRestricted && RESTRICTED.equals(rating));
    }
}
