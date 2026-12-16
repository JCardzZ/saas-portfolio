package dev.portfolio.domain.model.jobs;

/**
 * Portales de empleo que publican sus ofertas en una API pública pensada para que otros las lean
 * (páginas de empleo propias, agregadores). Solo de estos se lee una oferta a partir de su enlace.
 * LinkedIn no está: exige iniciar sesión y sus condiciones prohíben leer sus páginas con un programa.
 */
public enum JobBoard {
    GREENHOUSE("Greenhouse"),
    LEVER("Lever"),
    ASHBY("Ashby");

    private final String displayName;

    JobBoard(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
