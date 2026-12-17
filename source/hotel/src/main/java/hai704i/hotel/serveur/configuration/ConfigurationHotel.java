package hai704i.hotel.serveur.configuration;

import hai704i.hotel.serveur.domaine.Chambre;
import hai704i.hotel.serveur.domaine.InfoHotel;
import hai704i.hotel.serveur.domaine.Partenaire;
import hai704i.hotel.serveur.domaine.PhotoChambre;
import hai704i.hotel.serveur.service.Catalogue;
import hai704i.hotel.serveur.service.Partenaires;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Construit les objets du métier à partir de la configuration. */
@Configuration
public class ConfigurationHotel {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ConfigurationHotel.class);

    @Bean
    Clock horloge() {
        return Clock.systemDefaultZone();
    }

    @Bean
    Catalogue catalogue(HotelProprietes p) {
        if (p.nom() == null || p.code() == null || p.adresse() == null) {
            throw new IllegalStateException("Aucun hôtel configuré. Lancer avec : "
                    + "--spring.config.additional-location=file:config/hotel-peyrou.properties");
        }
        InfoHotel info = new InfoHotel(p.code(), p.nom(), p.adresse().pays(), p.adresse().ville(),
                p.adresse().rue(), p.adresse().numero(), p.etoiles());
        Map<String, PhotoChambre> photos = new HashMap<>();
        List<Chambre> chambres = p.chambres().stream().map(c -> {
            boolean photo = chargerPhoto(c, photos);
            return new Chambre(c.id(), c.type(), c.lits(), c.prixBaseCentimes(), photo);
        }).toList();
        JOURNAL.info("hôtel « {} » : {} chambre(s), {} photo(s), {} agence(s) partenaire(s)",
                p.nom(), chambres.size(), photos.size(), p.partenaires().size());
        return new Catalogue(info, chambres, photos);
    }

    @Bean
    Partenaires partenaires(HotelProprietes p) {
        return new Partenaires(p.partenaires().stream()
                .map(c -> new Partenaire(c.id(), c.secret(), c.tarifPourcent(), c.operations()))
                .toList());
    }

    /** Lit la photo d'une chambre (relative au dossier de lancement). Absente : pas de photo, pas de panne. */
    private static boolean chargerPhoto(HotelProprietes.ChambreConfig c, Map<String, PhotoChambre> photos) {
        if (c.photo() == null || c.photo().isBlank()) {
            return false;
        }
        Path fichier = Path.of(c.photo());
        try {
            photos.put(c.id(), new PhotoChambre(Files.readAllBytes(fichier), typeMedia(fichier)));
            return true;
        } catch (IOException e) {
            JOURNAL.warn("photo introuvable pour la chambre {} : {} (dossier courant : {})",
                    c.id(), fichier, Path.of("").toAbsolutePath());
            return false;
        }
    }

    private static String typeMedia(Path fichier) {
        String nom = fichier.getFileName().toString().toLowerCase(Locale.ROOT);
        if (nom.endsWith(".png")) {
            return "image/png";
        }
        return nom.endsWith(".jpg") || nom.endsWith(".jpeg") ? "image/jpeg" : "application/octet-stream";
    }
}
