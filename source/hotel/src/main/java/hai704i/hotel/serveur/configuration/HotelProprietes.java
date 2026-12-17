package hai704i.hotel.serveur.configuration;

import hai704i.hotel.serveur.domaine.Operation;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration de TOUT ce qui distingue un hôtel d'un autre, donc d'un fichier de configuration
 * (config/hotel-peyrou.properties...) : son identité, ses chambres, ses photos, ses agences
 * partenaires avec leur secret et leur tarif, sa lenteur simulée. Aucune recompilation
 */
@ConfigurationProperties(prefix = "hotel")
public record HotelProprietes(
        String code,
        String nom,
        AdresseConfig adresse,
        int etoiles,
        /** Latence simulée avant chaque réponse : sert à fabriquer un "hôtel lent" */
        @DefaultValue("0ms") Duration latence,
        List<ChambreConfig> chambres,
        List<PartenaireConfig> partenaires) {

    public HotelProprietes {
        chambres = chambres == null ? List.of() : chambres;
        partenaires = partenaires == null ? List.of() : partenaires;
    }

    public record AdresseConfig(String pays, String ville, String rue, String numero) { }

    public record ChambreConfig(String id, String type, int lits, long prixBaseCentimes, String photo) { }

    public record PartenaireConfig(
            String id,
            String secret,
            int tarifPourcent,
            @DefaultValue({"RECHERCHER", "CONSULTER", "RESERVER"}) Set<Operation> operations) { }
}
