package dev.portfolio.domain.model.jobs;

import java.util.List;

/**
 * Lo que devuelve el motor de IA al analizar una oferta, SIN filtrar: lo redacta un modelo a partir
 * de un texto que no controlamos, así que quien lo use debe sanearlo (forma, tamaños y rangos).
 */
public record JobOfferAnalysisDomain(String title, String company, String location, String workMode, String salary,
                                     String language, List<String> requirements, Integer score, String summary,
                                     List<String> matched, List<String> gaps, List<String> redFlags) {
}
