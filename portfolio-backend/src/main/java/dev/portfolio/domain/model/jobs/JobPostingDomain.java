package dev.portfolio.domain.model.jobs;

import java.util.ArrayList;
import java.util.List;

/**
 * Una oferta leída de un portal compatible, ya en texto plano. Lo escribe un tercero: se trata
 * como datos (se pasa al modelo igual que una oferta pegada).
 *
 * @param details líneas de datos sueltos que da el portal (modalidad, contrato, salario…)
 */
public record JobPostingDomain(String title, String company, String location, List<String> details, String description) {

    public JobPostingDomain {
        details = details == null ? List.of() : List.copyOf(details);
    }

    /** La oferta como se habría pegado a mano: título, empresa, ubicación, datos y descripción. */
    public String asText() {
        List<String> lines = new ArrayList<>();
        add(lines, title, "");
        add(lines, company, "Empresa: ");
        add(lines, location, "Ubicación: ");
        details.forEach(detail -> add(lines, detail, ""));
        String header = String.join("\n", lines);
        String body = description == null ? "" : description.strip();
        return (header + "\n\n" + body).strip();
    }

    private static void add(List<String> lines, String value, String label) {
        if (value != null && !value.isBlank()) {
            lines.add(label + value.strip());
        }
    }
}
