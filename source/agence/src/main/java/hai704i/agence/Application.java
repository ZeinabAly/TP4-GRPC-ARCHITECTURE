package hai704i.agence;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Le processus AGENCE : serveur gRPC pour le comparateur (port : spring.grpc.server.port) et client
 * gRPC des hôtels. Une agence = un processus = un port. Pour en lancer plusieurs :
 *   java -jar agence.jar --spring.config.additional-location=file:config/agence-soleil.properties
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
