package hai704i.hotel.serveur.service;

import hai704i.hotel.serveur.domaine.Chambre;
import hai704i.hotel.serveur.domaine.InfoHotel;
import hai704i.hotel.serveur.domaine.Operation;
import hai704i.hotel.serveur.domaine.Partenaire;
import hai704i.hotel.serveur.domaine.PhotoChambre;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Un hôtel de test (3 chambres, 3 agences) partagé par les tests du métier et du service gRPC. */
public final class JeuDEssai {

    private JeuDEssai() {
    }

    public static ServiceHotel serviceHotel(DepotMemoire depot) {
        InfoHotel info = new InfoHotel("TST", "Hotel Test", "France", "Montpellier", "Rue du Test", "1", 3);
        Catalogue catalogue = new Catalogue(info, List.of(
                new Chambre("T-1", "Simple", 1, 8_000, false),
                new Chambre("T-2", "Double", 2, 10_000, true),
                new Chambre("T-3", "Familiale", 4, 20_000, false)),
                Map.of("T-2", new PhotoChambre(new byte[]{1, 2, 3}, "image/jpeg")));
        Partenaires partenaires = new Partenaires(List.of(
                new Partenaire("agence-soleil", "secret-soleil", 90, Set.of(Operation.values())),
                new Partenaire("agence-horizon", "secret-horizon", 105, Set.of(Operation.values())),
                new Partenaire("agence-vitrine", "secret-vitrine", 100,
                        Set.of(Operation.RECHERCHER, Operation.CONSULTER))));
        Clock horloge = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        return new ServiceHotel(catalogue, partenaires, depot, horloge);
    }
}
