package hai704i.comparateur.cli;

import hai704i.comparateur.metier.Comparateur;
import hai704i.comparateur.metier.Confirmation;
import hai704i.comparateur.metier.DemandeReservation;
import hai704i.comparateur.metier.EchecAgence;
import hai704i.comparateur.metier.EcouteurRecherche;
import hai704i.comparateur.metier.Incident;
import hai704i.comparateur.metier.Montants;
import hai704i.comparateur.metier.Offre;
import hai704i.comparateur.metier.Photo;
import hai704i.comparateur.metier.Recherche;
import hai704i.comparateur.metier.Sejour;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * La console. Elle ne construit AUCUN message gRPC et ne connaît AUCUN statut : elle parle au
 * {@link Comparateur} (métier) et lit des {@link EchecAgence} dans le vocabulaire du comparateur.
 * Tout ce qui est gRPC vit dans le paquetage client.
 */
public class ConsoleComparateur {

    private final Comparateur comparateur;
    private final List<String> agences;
    private final BufferedReader entree;
    private final PrintStream sortie;
    private final boolean reafficherLaSaisie;
    private final Ouvreur ouvreur;
    private final Path dossierPhotos;

    /** Le classement de la dernière recherche terminée : « voir 3 » désigne sa 3e ligne. */
    private List<Offre> classement = List.of();
    /** La dernière demande de réservation envoyée : « rejouer » la renvoie TELLE QUELLE (même clé). */
    private DemandeReservation derniereDemande;

    public ConsoleComparateur(Comparateur comparateur, List<String> agences, BufferedReader entree,
                              PrintStream sortie, boolean reafficherLaSaisie) {
        this(comparateur, agences, entree, sortie, reafficherLaSaisie, Ouvreur.systeme(), Path.of("photos-recues"));
    }

    public ConsoleComparateur(Comparateur comparateur, List<String> agences, BufferedReader entree,
                              PrintStream sortie, boolean reafficherLaSaisie, Ouvreur ouvreur, Path dossierPhotos) {
        this.comparateur = comparateur;
        this.agences = agences;
        this.entree = entree;
        this.sortie = sortie;
        this.reafficherLaSaisie = reafficherLaSaisie;
        this.ouvreur = ouvreur;
        this.dossierPhotos = dossierPhotos;
    }

    public void executer() throws IOException {
        sortie.println("=== Comparateur d'offres d'hôtels (gRPC) ===");
        sortie.println("Agences interrogées : " + String.join(", ", agences));
        aide();
        while (true) {
            String ligne = lire("\ncomparateur> ");
            if (ligne == null) {
                return;
            }
            String[] mots = ligne.strip().split("\\s+");
            String commande = mots[0].toLowerCase();
            try {
                switch (commande) {
                    case "" -> { }
                    case "aide", "?" -> aide();
                    case "chercher" -> chercher();
                    case "offres" -> afficherClassement();
                    case "voir" -> voir(numero(mots));
                    case "photo" -> photo(numero(mots));
                    case "reserver" -> reserver(numero(mots));
                    case "rejouer" -> rejouer();
                    case "quitter", "q" -> {
                        return;
                    }
                    default -> sortie.println("Commande inconnue : '" + commande + "'. Tapez « aide ».");
                }
            } catch (EchecAgence e) {
                sortie.println("Échec : " + e.libelle());
            } catch (IllegalArgumentException e) {
                sortie.println("Saisie invalide : " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void aide() {
        sortie.println("Commandes : chercher | offres | voir N | photo N | reserver N | rejouer | aide | quitter");
        sortie.println("  chercher   lance une recherche chez toutes les agences (offres au fil de l'eau)");
        sortie.println("  voir N     détail de l'offre n° N du dernier classement");
        sortie.println("  photo N    reçoit la photo de la chambre, l'enregistre et l'ouvre");
        sortie.println("  reserver N réserve l'offre n° N et affiche la référence");
        sortie.println("  rejouer    renvoie la dernière réservation TELLE QUELLE (même clé : pas de doublon)");
    }

    // ------------------------------------------------------------ chercher

    private void chercher() throws IOException, InterruptedException {
        LocalDate demain = LocalDate.now().plusDays(30);
        LocalDate arrivee = date("Arrivée (AAAA-MM-JJ)", demain);
        LocalDate depart = date("Départ  (AAAA-MM-JJ)", arrivee.plusDays(3));
        if (!depart.isAfter(arrivee)) {
            throw new IllegalArgumentException("le départ doit être après l'arrivée");
        }
        int personnes = entier("Personnes (1 à 10)", 2);
        String plafondTexte = lire("Prix maximal en euros (vide : aucun) [vide] : ");
        Long plafond = plafondTexte == null || plafondTexte.isBlank() ? null : Montants.centimes(plafondTexte);

        sortie.println("\nRecherche du " + arrivee + " au " + depart + ", " + personnes + " personne(s), plafond : "
                + (plafond == null ? "aucun" : Montants.euros(plafond)));
        sortie.println("Les offres s'affichent à mesure qu'elles arrivent...");
        Recherche recherche = comparateur.rechercher(new Sejour(arrivee.toString(), depart.toString(), personnes),
                plafond, new EcouteurRecherche() {
                    @Override
                    public void offre(Offre o) {
                        sortie.println("  + " + ligne(o));
                    }

                    @Override
                    public void incident(Incident i) {
                        sortie.println("  ! " + i.texte());
                    }

                    @Override
                    public void fin(List<Offre> c, boolean annulee) {
                        classement = c;
                    }
                });
        recherche.attendre();
        sortie.println("\nRecherche terminée : " + classement.size() + " offre(s).");
        afficherClassement();
    }

    private void afficherClassement() {
        if (classement.isEmpty()) {
            sortie.println("Aucune offre. (Une recherche sans résultat n'est pas une erreur.)");
            return;
        }
        sortie.println("Classement final par prix :");
        for (int i = 0; i < classement.size(); i++) {
            sortie.printf("  %2d. %s%n", i + 1, ligne(classement.get(i)));
        }
    }

    private static String ligne(Offre o) {
        return String.format("%12s  %-18s %-5s %-9s %d lit(s) %d nuit(s)  [%s]", o.prixTexte(), o.hotel(),
                o.etoilesTexte(), o.chambre(), o.lits(), o.nuits(), o.agence());
    }

    // ------------------------------------------------- voir, photo, réserver

    private void voir(Offre o) {
        Offre d = comparateur.consulter(o);
        sortie.println("Offre de " + d.agence() + " :");
        sortie.println("  Hôtel     : " + d.hotel() + " " + d.etoilesTexte() + " (" + d.etoiles() + " étoiles)");
        sortie.println("  Adresse   : " + d.adresse());
        sortie.println("  Chambre   : " + d.chambre() + ", " + d.lits() + " lit(s)");
        sortie.println("  Séjour    : " + d.nuits() + " nuit(s)");
        sortie.println("  Prix      : " + d.prixTexte() + " (au tarif de " + d.agence() + ")");
        sortie.println("  Photo     : " + (d.photo() ? "disponible (commande « photo »)" : "aucune"));
    }

    private void photo(Offre o) throws IOException {
        Photo p = comparateur.photo(o);
        Files.createDirectories(dossierPhotos);
        String nom = o.id().replaceAll("[^A-Za-z0-9]+", "-") + "." + p.extension();
        Path fichier = dossierPhotos.resolve(nom);
        Files.write(fichier, p.contenu());
        sortie.println("Photo reçue : " + p.typeMedia() + ", " + p.contenu().length + " octets -> " + fichier);
        sortie.println(ouvreur.ouvrir(fichier) ? "Image ouverte." : "(Ouverture automatique impossible ici : ouvrez le fichier.)");
    }

    private void reserver(Offre o) throws IOException {
        sortie.println("Réservation de : " + ligne(o));
        String nom = lire("Nom du client : ");
        String prenom = lire("Prénom du client : ");
        if (nom == null || nom.isBlank() || prenom == null || prenom.isBlank()) {
            throw new IllegalArgumentException("nom et prénom sont obligatoires");
        }
        derniereDemande = comparateur.nouvelleDemande(o, nom.strip(), prenom.strip());
        envoyer();
    }

    private void rejouer() {
        if (derniereDemande == null) {
            sortie.println("Aucune réservation à rejouer : faites d'abord « reserver N ».");
            return;
        }
        sortie.println("Renvoi de la MÊME demande (clé " + derniereDemande.cle().substring(0, 8) + "...)");
        envoyer();
    }

    private void envoyer() {
        try {
            Confirmation c = comparateur.reserver(derniereDemande);
            sortie.println(c.rejeu()
                    ? "REJEU reconnu : réservation déjà faite, AUCUN doublon. Référence : " + c.reference()
                    : "Réservation confirmée. Référence : " + c.reference());
            sortie.println("  " + c.hotel() + " pour " + Montants.euros(c.prixCentimes()) + " via " + c.agence());
        } catch (EchecAgence e) {
            sortie.println("Échec : " + e.libelle());
            if (e.nature().incertain()) {
                sortie.println("Résultat INCERTAIN : la réservation a peut-être été faite. "
                        + "Tapez « rejouer » : même demande, même clé, jamais de doublon.");
            } else if (e.nature() == EchecAgence.Nature.CHAMBRE_PRISE) {
                sortie.println("Relancez une recherche pour obtenir d'autres offres.");
            }
        }
    }

    // ------------------------------------------------------------ saisie

    private Offre numero(String[] mots) {
        if (classement.isEmpty()) {
            throw new IllegalArgumentException("aucune offre : lancez d'abord « chercher »");
        }
        if (mots.length < 2) {
            throw new IllegalArgumentException("indiquez le numéro de l'offre, par exemple « " + mots[0] + " 1 »");
        }
        try {
            int n = Integer.parseInt(mots[1]);
            if (n < 1 || n > classement.size()) {
                throw new IllegalArgumentException("numéro hors liste (1 à " + classement.size() + ")");
            }
            return classement.get(n - 1);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + mots[1] + "' n'est pas un numéro");
        }
    }

    private LocalDate date(String question, LocalDate defaut) throws IOException {
        String t = lire(question + " [" + defaut + "] : ");
        try {
            return t == null || t.isBlank() ? defaut : LocalDate.parse(t.strip());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("date illisible '" + t + "' (format AAAA-MM-JJ)");
        }
    }

    private int entier(String question, int defaut) throws IOException {
        String t = lire(question + " [" + defaut + "] : ");
        try {
            return t == null || t.isBlank() ? defaut : Integer.parseInt(t.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + t + "' n'est pas un nombre");
        }
    }

    /** Affiche l'invite, lit une ligne ; la réaffiche si l'entrée est redirigée (script, enregistrement). */
    private String lire(String invite) throws IOException {
        sortie.print(invite);
        sortie.flush();
        String ligne = entree.readLine();
        if (ligne != null && reafficherLaSaisie) {
            sortie.println(ligne);
        }
        return ligne;
    }
}
