package hai704i.hotel.serveur.depot.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** La table RESERVATION */
@Entity
@Table(name = "RESERVATION")
public class ReservationEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long numero;

    @Column(nullable = false, unique = true)
    private String codeReference;

    @Column(nullable = false)
    private String chambreId;

    @Column(nullable = false)
    private LocalDate arrivee;

    @Column(nullable = false)
    private LocalDate depart;

    @Column(nullable = false)
    private int personnes;

    @Column(nullable = false)
    private String agenceId;

    @Column(nullable = false)
    private String nom;

    @Column(nullable = false)
    private String prenom;

    @Column(nullable = false)
    private long prixSejourCentimes;

    @Column(nullable = false)
    private String cleIdempotence;

    @Column(nullable = false, unique = true)
    private String cleRejeu;

    protected ReservationEntite() {
        // exigé par JPA
    }

    ReservationEntite(String codeReference, String chambreId, LocalDate arrivee, LocalDate depart,
                      int personnes, String agenceId, String nom, String prenom,
                      long prixSejourCentimes, String cleIdempotence) {
        this.codeReference = codeReference;
        this.chambreId = chambreId;
        this.arrivee = arrivee;
        this.depart = depart;
        this.personnes = personnes;
        this.agenceId = agenceId;
        this.nom = nom;
        this.prenom = prenom;
        this.prixSejourCentimes = prixSejourCentimes;
        this.cleIdempotence = cleIdempotence;
        this.cleRejeu = cleRejeu(agenceId, cleIdempotence);
    }

    static String cleRejeu(String agenceId, String cle) {
        return agenceId + "|" + cle;
    }

    String getCodeReference() { return codeReference; }
    String getChambreId() { return chambreId; }
    LocalDate getArrivee() { return arrivee; }
    LocalDate getDepart() { return depart; }
    int getPersonnes() { return personnes; }
    String getAgenceId() { return agenceId; }
    String getNom() { return nom; }
    String getPrenom() { return prenom; }
    long getPrixSejourCentimes() { return prixSejourCentimes; }
    String getCleIdempotence() { return cleIdempotence; }
}
