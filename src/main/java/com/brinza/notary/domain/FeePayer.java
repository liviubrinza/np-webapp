package com.brinza.notary.domain;

/** Which side of an act pays an extra fixed fee (Utilitare &gt; Onorarii). */
public enum FeePayer {
    BUYER("Cumpărător"),
    SELLER("Vânzător");

    private final String displayName;

    FeePayer(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
