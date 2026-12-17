package hai704i.hotel.serveur.domaine;

import java.util.Set;

/**
 * Une agence partenaire, telle que l'hôtel la connaît (lue dans sa configuration).
 *
 * @param tarifPourcent le pourcentage du prix de base facturé à cette agence (90, 105...)
 * @param operations    ce que cette agence a le droit de faire
 */
public record Partenaire(String id, String secret, int tarifPourcent, Set<Operation> operations) {

    public Partenaire {
        operations = Set.copyOf(operations);
    }
}
