package hai704i.agence.configuration;

import hai704i.agence.hotel.ConnexionsHotels;
import hai704i.agence.metier.ServiceAgence;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Assemble les objets de l'agence. Le métier ({@code ServiceAgence}) reste libre de tout Spring. */
@Configuration
public class ConfigurationAgence {

    @Bean
    ConnexionsHotels connexionsHotels(AgenceProprietes p) {
        if (p.id() == null || p.secret() == null) {
            throw new IllegalStateException("Aucune agence configurée. Lancer avec : "
                    + "--spring.config.additional-location=file:config/agence-soleil.properties");
        }
        return new ConnexionsHotels(p);
    }

    /** Un fil par hôtel interrogé en même temps ; fils « démon » pour ne pas retenir la JVM. */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService filsDeRecherche() {
        return Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "recherche-hotel");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean
    ServiceAgence serviceAgence(ConnexionsHotels connexions, ExecutorService filsDeRecherche) {
        return new ServiceAgence(connexions.passerelles(), filsDeRecherche);
    }
}
