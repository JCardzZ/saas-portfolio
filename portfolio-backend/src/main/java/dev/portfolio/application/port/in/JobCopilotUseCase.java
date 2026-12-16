package dev.portfolio.application.port.in;

import dev.portfolio.domain.model.jobs.JobOfferDomain;

import java.util.List;

/** Copiloto de búsqueda de empleo del administrador: captura ofertas y las evalúa frente a la trayectoria. */
public interface JobCopilotUseCase {

    /**
     * Extrae los datos de la oferta, la puntúa frente a la trayectoria y la guarda.
     *
     * @param description el texto de la oferta, copiado del portal
     * @param sourceUrl   enlace a la oferta, opcional; solo se guarda
     */
    JobOfferDomain capture(String description, String sourceUrl);

    List<JobOfferDomain> findAll();

    JobOfferDomain find(String id);

    void delete(String id);
}
