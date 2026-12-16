package dev.portfolio.domain.model.jobs;

import java.time.Instant;
import java.util.List;

/**
 * Una oferta de empleo capturada por el administrador y su evaluación.
 *
 * @param sourceUrl   enlace a la oferta; solo se guarda, nunca se abre desde el servidor
 * @param description el texto de la oferta tal como se pegó
 * @param contentHash huella del texto normalizado: evita capturar la misma oferta dos veces
 * @param salary      tal como aparece en la oferta (no se interpreta)
 * @param language    idioma de la oferta (ISO 639-1), o {@code null}
 */
public record JobOfferDomain(String id, String sourceUrl, String description, String contentHash, String title, String company,
                             String location, JobWorkMode workMode, String salary, String language, List<String> requirements,
                             JobFitDomain fit, JobOfferStatus status, Instant createdAt) {

    public JobOfferDomain {
        requirements = List.copyOf(requirements);
    }
}
