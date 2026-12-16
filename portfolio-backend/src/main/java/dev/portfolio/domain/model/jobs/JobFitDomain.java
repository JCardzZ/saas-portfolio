package dev.portfolio.domain.model.jobs;

import java.util.List;

/**
 * Cuánto encaja una oferta con la trayectoria.
 *
 * @param score    de 0 a 100
 * @param verdict  la lectura de {@code score} (siempre la que le corresponde)
 * @param matched  requisitos de la oferta que la trayectoria cubre
 * @param gaps     requisitos que la trayectoria no muestra
 * @param redFlags avisos: presencialidad, idioma, salario, tipo de contrato…
 */
public record JobFitDomain(int score, JobFitVerdict verdict, String summary, List<String> matched, List<String> gaps,
                           List<String> redFlags) {

    public JobFitDomain {
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("La puntuación va de 0 a 100: " + score);
        }
        if (verdict != JobFitVerdict.of(score)) {
            throw new IllegalArgumentException("El veredicto no corresponde a la puntuación " + score);
        }
        summary = summary == null ? "" : summary;
        matched = List.copyOf(matched);
        gaps = List.copyOf(gaps);
        redFlags = List.copyOf(redFlags);
    }

    public static JobFitDomain of(int score, String summary, List<String> matched, List<String> gaps, List<String> redFlags) {
        return new JobFitDomain(score, JobFitVerdict.of(score), summary, matched, gaps, redFlags);
    }
}
