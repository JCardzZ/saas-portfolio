package dev.portfolio.domain.model.jobs;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Una oferta de un portal compatible, reconocida en su enlace: el portal, la empresa y el id.
 * <p>
 * Es la barrera contra que el servidor llame a donde se le diga (SSRF): el enlace nunca se abre.
 * Solo se aceptan los dominios exactos de cada portal, sin usuario ni puerto, y la empresa y el id
 * deben encajar en patrones cerrados; con eso el adaptador construye él mismo la dirección de la API.
 */
public record JobBoardLink(JobBoard board, String company, String jobId) {

    private static final Pattern COMPANY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,99}");
    private static final Pattern NUMERIC_ID = Pattern.compile("\\d{1,20}");
    private static final Pattern UUID = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Set<String> GREENHOUSE_HOSTS = Set.of("boards.greenhouse.io", "job-boards.greenhouse.io");
    /** {@code /<empresa>/jobs/<id>}, en Greenhouse. */
    private static final Pattern GREENHOUSE_PATH = Pattern.compile("^/([^/]+)/jobs/([^/]+)/?$");
    /** {@code /<empresa>/<uuid>} y su página de solicitud, en Lever y Ashby. */
    private static final Pattern COMPANY_UUID_PATH = Pattern.compile("^/([^/]+)/([^/]+)(?:/(?:apply|application))?/?$");

    public JobBoardLink {
        if (board == null || company == null || !COMPANY.matcher(company).matches() || jobId == null) {
            throw new IllegalArgumentException("Enlace de oferta no válido");
        }
        boolean validId = board == JobBoard.GREENHOUSE ? NUMERIC_ID.matcher(jobId).matches() : UUID.matcher(jobId).matches();
        if (!validId) {
            throw new IllegalArgumentException("Id de oferta no válido para " + board.displayName());
        }
    }

    /** La oferta de un enlace, si es de un portal compatible; vacío para cualquier otro enlace. */
    public static Optional<JobBoardLink> parse(String url) {
        if (url == null) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (!Set.of("http", "https").contains(scheme) || uri.getUserInfo() != null || uri.getPort() != -1) {
            return Optional.empty();
        }
        if (GREENHOUSE_HOSTS.contains(host)) {
            return build(JobBoard.GREENHOUSE, GREENHOUSE_PATH.matcher(path));
        }
        if (host.equals("jobs.lever.co")) {
            return build(JobBoard.LEVER, COMPANY_UUID_PATH.matcher(path));
        }
        if (host.equals("jobs.ashbyhq.com")) {
            return build(JobBoard.ASHBY, COMPANY_UUID_PATH.matcher(path));
        }
        return Optional.empty();
    }

    private static Optional<JobBoardLink> build(JobBoard board, Matcher path) {
        if (!path.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new JobBoardLink(board, path.group(1), path.group(2)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
