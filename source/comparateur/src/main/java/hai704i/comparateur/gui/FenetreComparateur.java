package hai704i.comparateur.gui;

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
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

/**
 * L'interface graphique du comparateur (bonus E).
 *
 * <p>Deux règles tenues partout :
 * <ol>
 *   <li><b>Aucun gestionnaire d'événement ne contient d'appel gRPC.</b> Cette classe n'importe rien de
 *       {@code io.grpc} ni du contrat : elle parle au {@link Comparateur} (métier), exactement comme la
 *       console. La couche cliente gRPC est la même pour les deux.</li>
 *   <li><b>La fenêtre ne se fige jamais.</b> La recherche est lancée sans bloquer (le métier a ses propres
 *       fils) et ses résultats reviennent par {@code SwingUtilities.invokeLater} ; consulter, photo et
 *       réserver, qui attendent le réseau, tournent dans un {@link SwingWorker}.</li>
 * </ol>
 */
public class FenetreComparateur extends JFrame {

    private final Comparateur comparateur;
    private final OffresTableModel modele = new OffresTableModel();
    private final JTable tableau = new JTable(modele);
    private final JTextField champArrivee = new JTextField(LocalDate.now().plusDays(30).toString(), 9);
    private final JTextField champDepart = new JTextField(LocalDate.now().plusDays(33).toString(), 9);
    private final JSpinner champPersonnes = new JSpinner(new SpinnerNumberModel(2, 1, 10, 1));
    private final JTextField champPlafond = new JTextField(6);
    private final JButton boutonChercher = new JButton("Rechercher");
    private final JButton boutonAnnuler = new JButton("Annuler la recherche");
    private final JButton boutonVoir = new JButton("Détails et photo");
    private final JButton boutonReserver = new JButton("Réserver…");
    private final JButton boutonRejouer = new JButton("Rejouer la dernière réservation");
    private final JTextArea incidents = new JTextArea(4, 60);
    private final JLabel etat = new JLabel("Prêt.");

    private Recherche rechercheEnCours;
    private DemandeReservation derniereDemande;

    public FenetreComparateur(Comparateur comparateur, List<String> agences, Runnable surFermeture) {
        super("Comparateur d'offres d'hôtels (gRPC) — " + String.join(", ", agences));
        this.comparateur = comparateur;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (rechercheEnCours != null) {
                    rechercheEnCours.annuler();
                }
                // la fermeture des canaux attend le réseau : hors du fil graphique
                new Thread(() -> {
                    surFermeture.run();
                    System.exit(0);
                }, "fermeture").start();
                dispose();
            }
        });
        construire();
        brancher();
        etatBoutons(false);
        pack();
        setMinimumSize(new Dimension(900, 520));
        setLocationRelativeTo(null);
    }

    // ------------------------------------------------------------ construction

    private void construire() {
        JPanel formulaire = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        formulaire.add(new JLabel("Arrivée"));
        formulaire.add(champArrivee);
        formulaire.add(new JLabel("Départ"));
        formulaire.add(champDepart);
        formulaire.add(new JLabel("Personnes"));
        formulaire.add(champPersonnes);
        formulaire.add(new JLabel("Prix max (€, vide = aucun)"));
        formulaire.add(champPlafond);
        formulaire.add(boutonChercher);
        formulaire.add(boutonAnnuler);
        formulaire.setBorder(BorderFactory.createTitledBorder("Séjour (dates AAAA-MM-JJ)"));

        tableau.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tableau.setRowHeight(22);
        tableau.getColumnModel().getColumn(0).setPreferredWidth(40);
        tableau.getColumnModel().getColumn(1).setPreferredWidth(110);
        tableau.getColumnModel().getColumn(2).setPreferredWidth(170);
        JScrollPane defilementOffres = new JScrollPane(tableau);
        defilementOffres.setBorder(BorderFactory.createTitledBorder("Offres (au fil de l'eau, puis classement final par prix)"));

        incidents.setEditable(false);
        JScrollPane defilementIncidents = new JScrollPane(incidents);
        defilementIncidents.setBorder(BorderFactory.createTitledBorder("Incidents : qui n'a pas répondu, et pourquoi"));

        JSplitPane milieu = new JSplitPane(JSplitPane.VERTICAL_SPLIT, defilementOffres, defilementIncidents);
        milieu.setResizeWeight(0.8);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        actions.add(boutonVoir);
        actions.add(boutonReserver);
        actions.add(boutonRejouer);
        JPanel bas = new JPanel(new GridLayout(2, 1));
        bas.add(actions);
        etat.setBorder(BorderFactory.createEmptyBorder(0, 10, 6, 10));
        bas.add(etat);

        setLayout(new BorderLayout());
        add(formulaire, BorderLayout.NORTH);
        add(milieu, BorderLayout.CENTER);
        add(bas, BorderLayout.SOUTH);
    }

    /** Les gestionnaires : chacun appelle le MÉTIER, jamais gRPC. */
    private void brancher() {
        boutonChercher.addActionListener(e -> chercher());
        boutonAnnuler.addActionListener(e -> {
            if (rechercheEnCours != null) {
                rechercheEnCours.annuler();
                etat.setText("Annulation demandée...");
            }
        });
        boutonVoir.addActionListener(e -> offreChoisie().ifPresent(this::voir));
        boutonReserver.addActionListener(e -> offreChoisie().ifPresent(this::reserver));
        boutonRejouer.addActionListener(e -> rejouer());
        tableau.getSelectionModel().addListSelectionListener(e -> mettreAJourBoutons());
    }

    // ------------------------------------------------------------ recherche

    private void chercher() {
        Sejour sejour;
        Long plafond;
        try {
            LocalDate arrivee = LocalDate.parse(champArrivee.getText().strip());
            LocalDate depart = LocalDate.parse(champDepart.getText().strip());
            if (!depart.isAfter(arrivee)) {
                throw new IllegalArgumentException("le départ doit être après l'arrivée");
            }
            sejour = new Sejour(arrivee.toString(), depart.toString(), (Integer) champPersonnes.getValue());
            String texte = champPlafond.getText();
            plafond = texte == null || texte.isBlank() ? null : Montants.centimes(texte);
        } catch (DateTimeParseException e) {
            erreur("Date illisible : utilisez le format AAAA-MM-JJ.");
            return;
        } catch (IllegalArgumentException e) {
            erreur(e.getMessage());
            return;
        }
        modele.vider();
        incidents.setText("");
        etat.setText("Recherche en cours : les offres s'affichent à mesure qu'elles arrivent...");
        etatBoutons(true);
        rechercheEnCours = comparateur.rechercher(sejour, plafond, new EcouteurRecherche() {
            // Appelé par un fil du métier : on repasse TOUJOURS par le fil graphique.
            @Override
            public void offre(Offre o) {
                SwingUtilities.invokeLater(() -> {
                    modele.ajouter(o);
                    etat.setText(modele.getRowCount() + " offre(s) reçue(s)...");
                });
            }

            @Override
            public void incident(Incident i) {
                SwingUtilities.invokeLater(() -> incidents.append("• " + i.texte() + "\n"));
            }

            @Override
            public void fin(List<Offre> classement, boolean annulee) {
                SwingUtilities.invokeLater(() -> {
                    modele.remplacerParClassement(classement);
                    etat.setText((annulee ? "Recherche annulée" : "Recherche terminée") + " : " + classement.size()
                            + " offre(s), classées par prix.");
                    etatBoutons(false);
                });
            }
        });
    }

    // ------------------------------------------------- détails, photo, réservation

    private void voir(Offre offre) {
        etat.setText("Consultation de l'offre...");
        travailler(() -> {
            Offre detail = comparateur.consulter(offre);
            Photo photo = detail.photo() ? comparateur.photo(offre) : null;
            return new Object[]{detail, photo};
        }, resultat -> {
            etat.setText("Prêt.");
            afficherDetail((Offre) resultat[0], (Photo) resultat[1]);
        });
    }

    private void afficherDetail(Offre d, Photo photo) {
        JDialog boite = new JDialog(this, "Offre — " + d.hotel(), true);
        JTextArea texte = new JTextArea(
                d.hotel() + " " + d.etoilesTexte() + "\n" + d.adresse() + "\n\n"
                        + "Chambre : " + d.chambre() + ", " + d.lits() + " lit(s)\n"
                        + "Séjour : " + d.nuits() + " nuit(s)\n"
                        + "Prix : " + d.prixTexte() + " (tarif de " + d.agence() + ")\n");
        texte.setEditable(false);
        texte.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        boite.setLayout(new BorderLayout());
        boite.add(texte, BorderLayout.NORTH);
        if (photo != null) {
            boite.add(new JLabel(new ImageIcon(photo.contenu())), BorderLayout.CENTER);
            JButton enregistrer = new JButton("Enregistrer la photo");
            enregistrer.addActionListener(e -> enregistrer(d, photo));
            JPanel pied = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            pied.add(enregistrer);
            boite.add(pied, BorderLayout.SOUTH);
        } else {
            boite.add(new JLabel("Pas de photo pour cette chambre.", JLabel.CENTER), BorderLayout.CENTER);
        }
        boite.pack();
        boite.setLocationRelativeTo(this);
        boite.setVisible(true);
    }

    private void enregistrer(Offre d, Photo photo) {
        try {
            Path dossier = Path.of("photos-recues");
            Files.createDirectories(dossier);
            Path fichier = dossier.resolve(d.id().replaceAll("[^A-Za-z0-9]+", "-") + "." + photo.extension());
            Files.write(fichier, photo.contenu());
            etat.setText("Photo enregistrée : " + fichier.toAbsolutePath());
        } catch (IOException e) {
            erreur("Enregistrement impossible : " + e.getMessage());
        }
    }

    private void reserver(Offre offre) {
        JTextField nom = new JTextField(14);
        JTextField prenom = new JTextField(14);
        JPanel formulaire = new JPanel(new GridLayout(0, 2, 6, 6));
        formulaire.add(new JLabel("Nom"));
        formulaire.add(nom);
        formulaire.add(new JLabel("Prénom"));
        formulaire.add(prenom);
        int reponse = JOptionPane.showConfirmDialog(this, formulaire,
                "Réserver : " + offre.hotel() + " — " + offre.prixTexte(), JOptionPane.OK_CANCEL_OPTION);
        if (reponse != JOptionPane.OK_OPTION) {
            return;
        }
        if (nom.getText().isBlank() || prenom.getText().isBlank()) {
            erreur("Le nom et le prénom sont obligatoires.");
            return;
        }
        derniereDemande = comparateur.nouvelleDemande(offre, nom.getText().strip(), prenom.getText().strip());
        mettreAJourBoutons();
        envoyerDemande();
    }

    private void rejouer() {
        if (derniereDemande != null) {
            etat.setText("Renvoi de la MÊME demande (même clé de rejeu)...");
            envoyerDemande();
        }
    }

    private void envoyerDemande() {
        DemandeReservation demande = derniereDemande;
        etat.setText("Réservation en cours...");
        travailler(() -> comparateur.reserver(demande), (Confirmation c) -> {
            etat.setText(c.rejeu() ? "Rejeu reconnu, aucun doublon : " + c.reference() : "Réservation confirmée : " + c.reference());
            JOptionPane.showMessageDialog(this,
                    (c.rejeu() ? "Demande REJOUÉE : la réservation existait déjà (aucun doublon).\n\n" : "Réservation confirmée.\n\n")
                            + "Référence : " + c.reference() + "\nHôtel : " + c.hotel() + "\nPrix : "
                            + Montants.euros(c.prixCentimes()) + "\nAgence : " + c.agence(),
                    "Réservation", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    // ------------------------------------------------------------ utilitaires

    /**
     * Exécute un appel qui attend le réseau HORS du fil graphique, puis rend le résultat (ou l'échec)
     * au fil graphique. La fenêtre reste utilisable pendant l'attente.
     */
    private <T> void travailler(Supplier<T> appel, java.util.function.Consumer<T> quandPret) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return appel.get();
            }

            @Override
            protected void done() {
                try {
                    quandPret.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    echec(e.getCause());
                }
            }
        }.execute();
    }

    private void echec(Throwable cause) {
        if (cause instanceof EchecAgence e) {
            etat.setText("Échec : " + e.libelle());
            String conseil = e.nature().incertain() && derniereDemande != null
                    ? "\n\nRésultat INCERTAIN : la réservation a peut-être été faite.\n"
                    + "Utilisez « Rejouer la dernière réservation » : même demande, même clé, jamais de doublon."
                    : e.nature() == EchecAgence.Nature.CHAMBRE_PRISE ? "\n\nRelancez une recherche." : "";
            erreur(e.libelle() + conseil);
        } else {
            erreur("Erreur inattendue : " + cause);
        }
    }

    private java.util.Optional<Offre> offreChoisie() {
        int ligne = tableau.getSelectedRow();
        return ligne < 0 ? java.util.Optional.empty() : java.util.Optional.of(modele.offre(ligne));
    }

    private void erreur(String message) {
        JOptionPane.showMessageDialog(this, message, "Comparateur", JOptionPane.WARNING_MESSAGE);
    }

    private void etatBoutons(boolean rechercheEnCours) {
        boutonChercher.setEnabled(!rechercheEnCours);
        boutonAnnuler.setEnabled(rechercheEnCours);
        mettreAJourBoutons();
    }

    private void mettreAJourBoutons() {
        boolean choisie = tableau.getSelectedRow() >= 0;
        boutonVoir.setEnabled(choisie);
        boutonReserver.setEnabled(choisie);
        boutonRejouer.setEnabled(derniereDemande != null);
    }
}
