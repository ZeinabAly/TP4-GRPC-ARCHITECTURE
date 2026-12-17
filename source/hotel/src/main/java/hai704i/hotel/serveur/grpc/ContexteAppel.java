package hai704i.hotel.serveur.grpc;

import hai704i.hotel.serveur.domaine.Identite;
import io.grpc.Context;

/**
 * Ce que l'intercepteur lit dans les métadonnées et transmet au service par le Context gRPC.
 *
 * <p>Un service gRPC ne reçoit que la requête et l'observateur de réponse : il ne voit pas les
 * métadonnées de l'appel. Seul un intercepteur les voit, et les dépose dans le Context, attaché
 * au fil d'exécution de l'appel.
 */
final class ContexteAppel {

    static final Context.Key<String> AGENCE_ID = Context.key("x-agence-id");
    static final Context.Key<String> AGENCE_SECRET = Context.key("x-agence-secret");

    private ContexteAppel() {
    }

    /** L'identité prétendue par l'appelant (absente : valeurs nulles ou vides). Pas encore vérifiée. */
    static Identite identite() {
        return new Identite(AGENCE_ID.get(), AGENCE_SECRET.get());
    }
}
