package dev.portfolio.domain.model.jobs;

import java.util.Locale;

/** Modalidad de trabajo de una oferta. {@code UNKNOWN} cuando la oferta no lo dice. */
public enum JobWorkMode {
    REMOTE, HYBRID, ONSITE, UNKNOWN;

    /** La modalidad de un texto libre (la que escribe el modelo); {@code UNKNOWN} si no es ninguna conocida. */
    public static JobWorkMode parse(String value) {
        if (value == null) {
            return UNKNOWN;
        }
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return UNKNOWN;
        }
    }
}
