package hai704i.hotel.serveur.grpc;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.ForwardingServerCall.SimpleForwardingServerCall;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.stereotype.Component;

/**
 * Un intercepteur serveur : il voit passer chaque appel AVANT le service et APRÈS sa fin.
 *
 * <p>Il fait deux choses, et AUCUNE ne décide de rien :
 * <ol>
 *   <li>il lit l'identité de l'agence dans les métadonnées (« x-agence-id », « x-agence-secret »)
 *       et la dépose dans le Context : le service la vérifiera (voir Partenaires) ;</li>
 *   <li>il journalise la méthode, l'agence (JAMAIS son secret) et le statut final.</li>
 * </ol>
 * {@code @GlobalServerInterceptor} : Spring l'applique à tous les services du serveur.
 */
@Component
@GlobalServerInterceptor
public class InterceptionAppels implements ServerInterceptor {

    private static final Logger JOURNAL = LoggerFactory.getLogger(InterceptionAppels.class);

    static final Metadata.Key<String> AGENCE_ID =
            Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> AGENCE_SECRET =
            Metadata.Key.of("x-agence-secret", Metadata.ASCII_STRING_MARSHALLER);

    @Override
    public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> appel, Metadata entetes,
                                                       ServerCallHandler<Q, R> suite) {
        String methode = appel.getMethodDescriptor().getFullMethodName();
        String agence = entetes.get(AGENCE_ID);
        String secret = entetes.get(AGENCE_SECRET);
        JOURNAL.info("-> {} agence={}", methode, agence == null ? "-" : agence);

        ServerCall<Q, R> observe = new SimpleForwardingServerCall<>(appel) {
            @Override
            public void close(Status statut, Metadata fin) {
                JOURNAL.info("<- {} {}", methode, statut.getCode());
                super.close(statut, fin);
            }
        };
        // Valeurs vides plutôt que nulles : Context.withValue n'a pas à gérer le cas « absent ».
        Context contexte = Context.current()
                .withValue(ContexteAppel.AGENCE_ID, agence == null ? "" : agence)
                .withValue(ContexteAppel.AGENCE_SECRET, secret == null ? "" : secret);
        return Contexts.interceptCall(contexte, observe, entetes, suite);
    }
}
