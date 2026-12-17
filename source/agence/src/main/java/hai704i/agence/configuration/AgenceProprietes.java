package hai704i.agence.configuration;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Tout ce qui distingue une agence d'une autre : son identité chez les hôtels (id + secret), et la
 * LISTE des hôtels qu'elle interroge (code, nom, adresse:port). Ajouter un hôtel = une ligne dans
 * config/agence-XXX.properties, sans recompiler.
 */
@ConfigurationProperties(prefix = "agence")
public record AgenceProprietes(
        String id,
        String secret,
        String nom,
        /** Deadline de chaque appel de recherche, consultation ou photo vers un hôtel. */
        @DefaultValue("2s") Duration delaiHotel,
        /** Deadline d'une réservation (plus généreuse : l'hôtel écrit en base). */
        @DefaultValue("6s") Duration delaiReservation,
        List<HotelConfig> hotels) {

    public AgenceProprietes {
        hotels = hotels == null ? List.of() : hotels;
    }

    /** @param cible « hote:port », sans http:// */
    public record HotelConfig(String code, String nom, String cible) { }
}
