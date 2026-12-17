package hai704i.agence.metier;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/** Un faux hôtel configurable : rapide, bloqué jusqu'à un signal, ou en échec. */
public class FauxHotel implements PasserelleHotel {

    public final String code;
    public final String nom;
    public final List<OffreHotel> offres;
    /** Si non nul : l'hôtel attend ce signal avant de répondre (un hôtel LENT). */
    public CountDownLatch barriere;
    public EchecHotel echec;
    public final AtomicBoolean interrompu = new AtomicBoolean();
    /** Libéré dès que l'appel à cet hôtel a COMMENCÉ (pour qu'un test n'annule pas un appel pas encore parti). */
    public final CountDownLatch entre = new CountDownLatch(1);
    public String derniereCle;
    public String dernierIdRecu;

    public FauxHotel(String code, String nom, long... prix) {
        this.code = code;
        this.nom = nom;
        this.offres = new java.util.ArrayList<>();
        for (int i = 0; i < prix.length; i++) {
            // volontairement le MÊME identifiant dans tous les faux hôtels : « CH-0 », « CH-1 »...
            offres.add(new OffreHotel("CH-" + i, "Double", 2, new Sejour("2026-12-20", "2026-12-23", 2), 3, prix[i], false));
        }
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String nom() {
        return nom;
    }

    @Override
    public ReponseRecherche rechercher(Sejour sejour, Long prixMaxCentimes) {
        entre.countDown();
        if (barriere != null) {
            try {
                barriere.await();
            } catch (InterruptedException e) {
                interrompu.set(true);
                throw new EchecHotel(EchecHotel.Nature.ERREUR_HOTEL, "interrompu");
            }
        }
        if (echec != null) {
            throw echec;
        }
        return new ReponseRecherche(new InfoHotel(nom, 3, "Montpellier", "1 Rue du Test"), offres);
    }

    @Override
    public ReponseConsultation consulter(String idOffreHotel) {
        dernierIdRecu = idOffreHotel;
        if (echec != null) {
            throw echec;
        }
        return new ReponseConsultation(new InfoHotel(nom, 3, "Montpellier", "1 Rue du Test"), offres.get(0));
    }

    @Override
    public Photo photo(String idOffreHotel) {
        return new Photo(new byte[]{9}, "image/jpeg");
    }

    @Override
    public ReservationFaite reserver(String cle, String idOffreHotel, String nom, String prenom) {
        derniereCle = cle;
        dernierIdRecu = idOffreHotel;
        if (echec != null) {
            throw echec;
        }
        return new ReservationFaite(code.toUpperCase() + "-REF", false, 12_345);
    }
}
