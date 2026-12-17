package hai704i.hotel.serveur.service;

import static hai704i.hotel.serveur.service.RefusMetier.Nature.NON_AUTHENTIFIE;
import static hai704i.hotel.serveur.service.RefusMetier.Nature.NON_AUTORISE;

import hai704i.hotel.serveur.domaine.Identite;
import hai704i.hotel.serveur.domaine.Operation;
import hai704i.hotel.serveur.domaine.Partenaire;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les agences que l'hôtel connaît (sa configuration) et la vérification de leur identité.
 */
public class Partenaires {

    private final Map<String, Partenaire> parId = new LinkedHashMap<>();

    public Partenaires(List<Partenaire> partenaires) {
        for (Partenaire p : partenaires) {
            parId.put(p.id(), p);
        }
    }

    public Partenaire authentifier(Identite identite, Operation operation) {
        if (identite == null || identite.id() == null || identite.id().isBlank()
                || identite.secret() == null || identite.secret().isBlank()) {
            throw new RefusMetier(NON_AUTHENTIFIE, "identité de l'agence absente");
        }
        Partenaire p = parId.get(identite.id());
        if (p == null || !memeSecret(p.secret(), identite.secret())) {
            throw new RefusMetier(NON_AUTHENTIFIE, "identité ou secret de l'agence invalide");
        }
        if (!p.operations().contains(operation)) {
            throw new RefusMetier(NON_AUTORISE, "l'agence " + p.id() + " n'est pas autorisée à " + operation);
        }
        return p;
    }

    /** Comparaison à temps constant : la durée ne révèle pas combien de caractères sont justes */
    private static boolean memeSecret(String attendu, String recu) {
        return MessageDigest.isEqual(attendu.getBytes(StandardCharsets.UTF_8), recu.getBytes(StandardCharsets.UTF_8));
    }
}
