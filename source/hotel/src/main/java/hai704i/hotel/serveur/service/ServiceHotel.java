package hai704i.hotel.serveur.service;

import static hai704i.hotel.serveur.service.RefusMetier.Nature.CHAMBRE_PRISE;
import static hai704i.hotel.serveur.service.RefusMetier.Nature.CLE_REUTILISEE;
import static hai704i.hotel.serveur.service.RefusMetier.Nature.DEMANDE_INVALIDE;
import static hai704i.hotel.serveur.service.RefusMetier.Nature.INTROUVABLE;

import hai704i.hotel.serveur.depot.ReservationDepot;
import hai704i.hotel.serveur.domaine.Chambre;
import hai704i.hotel.serveur.domaine.Identite;
import hai704i.hotel.serveur.domaine.InfoHotel;
import hai704i.hotel.serveur.domaine.Offre;
import hai704i.hotel.serveur.domaine.Operation;
import hai704i.hotel.serveur.domaine.Partenaire;
import hai704i.hotel.serveur.domaine.PhotoChambre;
import hai704i.hotel.serveur.domaine.Reservation;
import hai704i.hotel.serveur.domaine.Sejour;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
   Les règles métier de l'hôtel
   Toutes les méthodes COMMENCENT par vérifier l'identité de l'agence :
   avant même de lire la demande.
 */
@Service
public class ServiceHotel {

    public static final int NUITS_MAX = 60;
    public static final int PERSONNES_MAX = 10;

    private final Catalogue catalogue;
    private final Partenaires partenaires;
    private final ReservationDepot depot;
    private final Clock horloge;

    public ServiceHotel(Catalogue catalogue, Partenaires partenaires, ReservationDepot depot, Clock horloge) {
        this.catalogue = catalogue;
        this.partenaires = partenaires;
        this.depot = depot;
        this.horloge = horloge;
    }

    public record ResultatRecherche(InfoHotel hotel, List<Offre> offres) { }

    public record DetailOffre(InfoHotel hotel, Offre offre) { }

    /** {@code rejeu} : vrai si la réservation existait déjà (demande rejouée avec la même clé) */
    public record Confirmation(Reservation reservation, boolean rejeu) { }

    // ------------------------ rechercher ------------------------------------

    public ResultatRecherche rechercher(Identite identite, String arrivee, String depart, int personnes,
                                        Long prixMaxCentimes) {
        Partenaire agence = partenaires.authentifier(identite, Operation.RECHERCHER);
        Sejour sejour = sejour(arrivee, depart, personnes);
        validerSejour(sejour);
        if (prixMaxCentimes != null) {
            exiger(prixMaxCentimes > 0, "le prix maximal doit être strictement positif");
        }
        List<Offre> offres = new ArrayList<>();
        for (Chambre chambre : catalogue.chambres()) {
            if (!convient(chambre, sejour) || depot.chevauche(chambre.id(), sejour.arrivee(), sejour.depart())) {
                continue;
            }
            Offre offre = offre(agence, chambre, sejour);
            if (prixMaxCentimes == null || offre.prixSejourCentimes() <= prixMaxCentimes) {
                offres.add(offre);
            }
        }
        offres.sort(Comparator.comparingLong(Offre::prixSejourCentimes).thenComparing(Offre::id));
        return new ResultatRecherche(catalogue.info(), List.copyOf(offres));
    }

    // ---------------------------- consulter --------------------------------

    public DetailOffre consulter(Identite identite, String idOffre) {
        Partenaire agence = partenaires.authentifier(identite, Operation.CONSULTER);
        return new DetailOffre(catalogue.info(), offreLibre(agence, idOffre));
    }

    public PhotoChambre photo(Identite identite, String idOffre) {
        Partenaire agence = partenaires.authentifier(identite, Operation.CONSULTER);
        Offre offre = offreLibre(agence, idOffre);
        return catalogue.photo(offre.chambre().id())
                .orElseThrow(() -> new RefusMetier(INTROUVABLE, "pas de photo pour la chambre " + offre.chambre().id()));
    }

    // --------------------------- réserver ---------------------------------

    /**
     Réserve une offre de manière idempotente (sans doublon en cas de réessai après expiration du délai)
     tout en utilisant synchronized pour garantir l'atomicité de la vérification et de l'enregistrement
     en base, évitant ainsi toute double réservation simultanée sur ce serveur
     */
    public synchronized Confirmation reserver(Identite identite, String cle, String idOffre,
                                              String nom, String prenom) {
        Partenaire agence = partenaires.authentifier(identite, Operation.RESERVER);
        exiger(cle != null && !cle.isBlank(), "la clé d'idempotence est obligatoire");
        exiger(nom != null && !nom.isBlank(), "le nom du client est obligatoire");
        exiger(prenom != null && !prenom.isBlank(), "le prénom du client est obligatoire");
        IdOffre id = IdOffre.lire(idOffre);

        // 1. Rejeu ? Testé AVANT les règles du séjour : rejouer une demande déjà acceptée doit
        //    donner la même réponse, même si, entre-temps, la date d'arrivée est passée
        Optional<Reservation> existante = depot.parCle(agence.id(), cle);
        if (existante.isPresent()) {
            Reservation r = existante.get();
            if (!memeDemande(r, id, nom, prenom)) {
                throw new RefusMetier(CLE_REUTILISEE, "la clé d'idempotence a déjà servi pour une autre demande");
            }
            return new Confirmation(r, true);
        }

        // 2. Nouvelle demande : toutes les règles
        validerSejour(id.sejour());
        Chambre chambre = chambre(id);
        if (depot.chevauche(chambre.id(), id.sejour().arrivee(), id.sejour().depart())) {
            throw new RefusMetier(CHAMBRE_PRISE, "la chambre " + chambre.id() + " est déjà prise pour ces nuits");
        }
        Offre offre = offre(agence, chambre, id.sejour());
        Reservation nouvelle = new Reservation(nouvelleReference(), chambre.id(), id.sejour(), agence.id(),
                nom.strip(), prenom.strip(), offre.prixSejourCentimes(), cle);
        return new Confirmation(depot.enregistrer(nouvelle), false);
    }

    // ----------------------- interne -------------------------------------

    /** Une offre qui existe ET est encore libre ; sinon INTROUVABLE (consulter, photo) */
    private Offre offreLibre(Partenaire agence, String idOffre) {
        IdOffre id = IdOffre.lire(idOffre);
        validerSejour(id.sejour());
        Chambre chambre = chambre(id);
        if (depot.chevauche(chambre.id(), id.sejour().arrivee(), id.sejour().depart())) {
            throw new RefusMetier(INTROUVABLE, "l'offre " + idOffre + " n'est plus disponible");
        }
        return offre(agence, chambre, id.sejour());
    }

    /** La chambre de l'offre ; INTROUVABLE si elle n'existe pas ou ne peut pas loger ces personnes */
    private Chambre chambre(IdOffre id) {
        Chambre chambre = catalogue.chambre(id.chambreId())
                .orElseThrow(() -> new RefusMetier(INTROUVABLE, "aucune chambre " + id.chambreId()));
        if (!convient(chambre, id.sejour())) {
            throw new RefusMetier(INTROUVABLE, "aucune offre " + id + " : la chambre ne loge pas "
                    + id.sejour().personnes() + " personne(s)");
        }
        return chambre;
    }

    /** Règle simple : un lit, une personne */
    private static boolean convient(Chambre chambre, Sejour sejour) {
        return chambre.lits() >= sejour.personnes();
    }

    /**
       Le prix d'une nuit pour CETTE agence : prix de base x tarif %, arrondi au centime, en entiers
       (jamais de flottant). Le prix de séjour est le prix de nuit x nombre de nuits.
     */
    private static Offre offre(Partenaire agence, Chambre chambre, Sejour sejour) {
        long nuit = (chambre.prixBaseCentimes() * agence.tarifPourcent() + 50) / 100;
        return new Offre(IdOffre.de(chambre.id(), sejour).toString(), chambre, sejour, nuit, nuit * sejour.nuits());
    }

    private static boolean memeDemande(Reservation r, IdOffre id, String nom, String prenom) {
        return r.chambreId().equals(id.chambreId())
                && r.sejour().equals(id.sejour())
                && r.nom().equalsIgnoreCase(nom.strip())
                && r.prenom().equalsIgnoreCase(prenom.strip());
    }

    private String nouvelleReference() {
        return catalogue.info().code() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    /** Construit le séjour ; une date illisible est une demande mal formée */
    private static Sejour sejour(String arrivee, String depart, int personnes) {
        try {
            return new Sejour(LocalDate.parse(arrivee), LocalDate.parse(depart), personnes);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new RefusMetier(DEMANDE_INVALIDE, "date illisible (format attendu : AAAA-MM-JJ) : '"
                    + arrivee + "' / '" + depart + "'");
        }
    }

    /** Les règles d'un séjour : dates cohérentes, pas dans le passé, durée et personnes bornées */
    private void validerSejour(Sejour s) {
        exiger(s.depart().isAfter(s.arrivee()), "le départ doit être après l'arrivée");
        exiger(!s.arrivee().isBefore(LocalDate.now(horloge)), "la date d'arrivée est dans le passé");
        exiger(s.nuits() <= NUITS_MAX, "séjour trop long (maximum " + NUITS_MAX + " nuits)");
        exiger(s.personnes() >= 1 && s.personnes() <= PERSONNES_MAX,
                "nombre de personnes impossible : " + s.personnes() + " (de 1 à " + PERSONNES_MAX + ")");
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new RefusMetier(DEMANDE_INVALIDE, message);
        }
    }
}
