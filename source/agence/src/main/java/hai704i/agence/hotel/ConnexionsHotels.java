package hai704i.agence.hotel;

import hai704i.agence.configuration.AgenceProprietes;
import hai704i.agence.metier.PasserelleHotel;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;

/**
 * UN canal par hôtel, créé UNE fois au démarrage, réutilisé par tous les appels et FERMÉ à l'arrêt
 * (méthode {@code destroy}, appelée par Spring). Un canal gère les connexions HTTP/2 et se
 * reconnecte tout seul quand l'hôtel redémarre : il ne se connecte qu'au premier appel.
 *
 * <p>La liste des hôtels vient de la configuration : en ajouter un ne demande aucune recompilation.
 */
public class ConnexionsHotels implements DisposableBean {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ConnexionsHotels.class);

    private final List<ManagedChannel> canaux = new ArrayList<>();
    private final List<PasserelleHotel> passerelles = new ArrayList<>();

    public ConnexionsHotels(AgenceProprietes p) {
        for (AgenceProprietes.HotelConfig h : p.hotels()) {
            // La cible est « hote:port », PAS une URL (« http://... » est refusé : piège 6).
            ManagedChannel canal = Grpc.newChannelBuilder(h.cible(), InsecureChannelCredentials.create()).build();
            canaux.add(canal);
            passerelles.add(new ClientHotel(h.code(), h.nom(), canal, p.id(), p.secret(),
                    p.delaiHotel().toMillis(), p.delaiReservation().toMillis()));
            JOURNAL.info("hôtel « {} » ({}) -> {} (deadline {} ms)", h.nom(), h.code(), h.cible(),
                    p.delaiHotel().toMillis());
        }
    }

    public List<PasserelleHotel> passerelles() {
        return List.copyOf(passerelles);
    }

    @Override
    public void destroy() throws InterruptedException {
        for (ManagedChannel canal : canaux) {
            canal.shutdown();
        }
        for (ManagedChannel canal : canaux) {
            if (!canal.awaitTermination(2, TimeUnit.SECONDS)) {
                canal.shutdownNow();
            }
        }
        JOURNAL.info("{} canal(aux) fermé(s)", canaux.size());
    }
}
