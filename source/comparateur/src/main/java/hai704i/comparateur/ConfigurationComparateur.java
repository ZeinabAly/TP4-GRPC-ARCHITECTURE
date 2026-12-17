package hai704i.comparateur;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * La configuration du comparateur (config/comparateur.properties) : la liste des agences à interroger
 * (nom + « hote:port ») et les délais. Ajouter une agence = ajouter des lignes, sans recompiler.
 */
public record ConfigurationComparateur(List<AgenceConfig> agences, long delaiAppelMs, long delaiRechercheMs,
                                       long delaiReservationMs) {

    /** @param cible « hote:port », sans http:// */
    public record AgenceConfig(String nom, String cible) { }

    public static ConfigurationComparateur lire(Path fichier) throws IOException {
        Properties p = new Properties();
        try (Reader lecteur = new InputStreamReader(Files.newInputStream(fichier), StandardCharsets.UTF_8)) {
            p.load(lecteur);
        }
        List<AgenceConfig> agences = new ArrayList<>();
        for (String cle : p.getProperty("comparateur.agences", "").split(",")) {
            String k = cle.strip();
            if (k.isEmpty()) {
                continue;
            }
            String cible = p.getProperty("comparateur.agence." + k + ".cible");
            if (cible == null) {
                throw new IOException("agence '" + k + "' sans cible dans " + fichier);
            }
            agences.add(new AgenceConfig(p.getProperty("comparateur.agence." + k + ".nom", k), cible.strip()));
        }
        return new ConfigurationComparateur(agences,
                Long.parseLong(p.getProperty("comparateur.delai-appel-ms", "4000")),
                Long.parseLong(p.getProperty("comparateur.delai-recherche-ms", "10000")),
                Long.parseLong(p.getProperty("comparateur.delai-reservation-ms", "10000")));
    }
}
