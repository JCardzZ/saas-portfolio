package dev.portfolio.domain.model.jobs;

/** Lectura de una puntuación de encaje: la misma escala en la API, en la interfaz y en los filtros. */
public enum JobFitVerdict {
    STRONG(80), GOOD(65), PARTIAL(45), WEAK(0);

    private final int from;

    JobFitVerdict(int from) {
        this.from = from;
    }

    public static JobFitVerdict of(int score) {
        for (JobFitVerdict verdict : values()) {
            if (score >= verdict.from) {
                return verdict;
            }
        }
        return WEAK;
    }
}
