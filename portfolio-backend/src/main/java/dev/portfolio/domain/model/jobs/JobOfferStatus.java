package dev.portfolio.domain.model.jobs;

/** En qué punto está la postulación. Toda oferta capturada empieza en {@code NEW}. */
public enum JobOfferStatus {
    NEW, APPLIED, INTERVIEW, OFFER, DISCARDED
}
