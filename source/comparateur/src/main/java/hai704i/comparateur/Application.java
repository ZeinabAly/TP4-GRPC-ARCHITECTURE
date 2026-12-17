package hai704i.comparateur;

import hai704i.comparateur.cli.ConsoleComparateur;
import hai704i.comparateur.client.ClientAgence;
import hai704i.comparateur.gui.FenetreComparateur;
import hai704i.comparateur.metier.Comparateur;
import hai704i.comparateur.metier.PasserelleAgence;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

/**
 * Le processus COMPARATEUR.
 *
 * <pre>
 *   java -jar comparateur/target/comparateur-1.0.0.jar                (console)
 *   java -jar comparateur/target/comparateur-1.0.0.jar --gui          (fenêtre Swing)
 *   ... --config=config/comparateur-complet.properties                (autre liste d'agences)
 * </pre>
 *
 * <p>Un canal par agence, créé ici UNE fois et fermé à l'arrêt. La CLI et la fenêtre reçoivent
 * seulement le {@link Comparateur} (métier) : elles ne voient ni canal, ni stub, ni statut.
 */
public class Application {

    public static void main(String[] args) throws Exception {
        boolean gui = false;
        Path configuration = Path.of("config", "comparateur.properties");
        for (String a : args) {
            if (a.equals("--gui")) {
                gui = true;
            } else if (a.startsWith("--config=")) {
                configuration = Path.of(a.substring("--config=".length()));
            } else {
                System.err.println("argument inconnu : " + a + "  (attendu : --gui, --config=fichier)");
                System.exit(2);
            }
        }
        ConfigurationComparateur config = ConfigurationComparateur.lire(configuration);

        List<ManagedChannel> canaux = new ArrayList<>();
        List<PasserelleAgence> agences = new ArrayList<>();
        for (ConfigurationComparateur.AgenceConfig a : config.agences()) {
            // La cible est « hote:port », PAS une URL « http://... ».
            ManagedChannel canal = Grpc.newChannelBuilder(a.cible(), InsecureChannelCredentials.create()).build();
            canaux.add(canal);
            agences.add(new ClientAgence(a.nom(), canal, config.delaiAppelMs(), config.delaiRechercheMs(),
                    config.delaiReservationMs()));
        }
        Comparateur comparateur = new Comparateur(agences);
        Runnable fermer = () -> fermer(canaux);

        if (gui) {
            SwingUtilities.invokeLater(() -> new FenetreComparateur(comparateur, config.agences().stream()
                    .map(a -> a.nom() + " (" + a.cible() + ")").toList(), fermer).setVisible(true));
        } else {
            try {
                new ConsoleComparateur(comparateur, config.agences().stream()
                        .map(a -> a.nom() + " (" + a.cible() + ")").toList(),
                        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                        System.out, System.console() == null).executer();
            } finally {
                fermer.run();
            }
        }
    }

    /** Ferme chaque canal proprement : shutdown, attente, puis shutdownNow si nécessaire. */
    private static void fermer(List<ManagedChannel> canaux) {
        canaux.forEach(ManagedChannel::shutdown);
        for (ManagedChannel c : canaux) {
            try {
                if (!c.awaitTermination(3, TimeUnit.SECONDS)) {
                    c.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                c.shutdownNow();
            }
        }
        System.out.println("Canaux fermés. Au revoir.");
    }
}
