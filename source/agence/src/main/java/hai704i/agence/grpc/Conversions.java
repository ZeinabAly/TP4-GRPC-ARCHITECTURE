package hai704i.agence.grpc;

import com.google.protobuf.ByteString;
import hai704i.agence.contrat.v1.Bilan;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.HotelEnEchec;
import hai704i.agence.contrat.v1.ObtenirPhotoReponse;
import hai704i.agence.contrat.v1.OffreAgence;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.agence.metier.EchecHotel;
import hai704i.agence.metier.IncidentHotel;
import hai704i.agence.metier.Photo;

/** Traduction objets du métier de l'agence -> messages du contrat de l'agence, à UN seul endroit. */
final class Conversions {

    private Conversions() {
    }

    static OffreAgence versMessage(hai704i.agence.metier.OffreAgence o) {
        var s = o.offre().sejour();
        return OffreAgence.newBuilder()
                .setIdOffre(o.id())                              // identifiant COMPOSÉ « hôtel|offre »
                .setCodeHotel(o.codeHotel())
                .setNomHotel(o.hotel().nom())
                .setEtoiles(o.hotel().etoiles())
                .setVille(o.hotel().ville())
                .setAdresse(o.hotel().adresse())
                .setTypeChambre(o.offre().typeChambre())
                .setNbLits(o.offre().lits())
                .setSejour(Sejour.newBuilder()
                        .setDateArrivee(s.arrivee()).setDateDepart(s.depart()).setNbPersonnes(s.personnes()))
                .setNuits(o.offre().nuits())
                .setPrixSejourCentimes(o.offre().prixSejourCentimes())
                .setPhotoDisponible(o.offre().photo())
                .build();
    }

    static EvenementRecherche evenement(hai704i.agence.metier.OffreAgence o) {
        return EvenementRecherche.newBuilder().setOffre(versMessage(o)).build();
    }

    static EvenementRecherche evenement(IncidentHotel i) {
        return EvenementRecherche.newBuilder().setEchec(HotelEnEchec.newBuilder()
                .setCodeHotel(i.codeHotel())
                .setNomHotel(i.nomHotel())
                .setCause(cause(i.cause()))
                .setDetail(i.detail() == null ? "" : i.detail())).build();
    }

    static EvenementRecherche evenement(hai704i.agence.metier.Bilan b) {
        return EvenementRecherche.newBuilder().setBilan(Bilan.newBuilder()
                .setHotelsInterroges(b.interroges())
                .setHotelsAyantRepondu(b.ayantRepondu())).build();
    }

    static ObtenirPhotoReponse versMessage(Photo p) {
        return ObtenirPhotoReponse.newBuilder()
                .setContenu(ByteString.copyFrom(p.contenu()))
                .setTypeMedia(p.typeMedia())
                .build();
    }

    static CauseEchec cause(EchecHotel.Nature n) {
        return switch (n) {
            case INJOIGNABLE -> CauseEchec.CAUSE_INJOIGNABLE;
            case TROP_LENT -> CauseEchec.CAUSE_TROP_LENT;
            case IDENTITE_REFUSEE -> CauseEchec.CAUSE_IDENTITE_REFUSEE;
            case NON_AUTORISEE -> CauseEchec.CAUSE_NON_AUTORISEE;
            case DEMANDE_REFUSEE -> CauseEchec.CAUSE_DEMANDE_REFUSEE;
            case INTROUVABLE, CHAMBRE_PRISE, ERREUR_HOTEL -> CauseEchec.CAUSE_ERREUR_HOTEL;
        };
    }
}
