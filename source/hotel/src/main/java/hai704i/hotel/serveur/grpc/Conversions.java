package hai704i.hotel.serveur.grpc;

import com.google.protobuf.ByteString;
import hai704i.hotel.contrat.v1.Adresse;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.serveur.domaine.InfoHotel;
import hai704i.hotel.serveur.domaine.PhotoChambre;
import hai704i.hotel.serveur.domaine.Sejour;


final class Conversions {

    private Conversions() {
    }

    static hai704i.hotel.contrat.v1.InfoHotel versMessage(InfoHotel h) {
        return hai704i.hotel.contrat.v1.InfoHotel.newBuilder()
                .setNom(h.nom())
                .setAdresse(Adresse.newBuilder()
                        .setPays(h.pays()).setVille(h.ville()).setRue(h.rue()).setNumero(h.numero()))
                .setEtoiles(h.etoiles())
                .build();
    }

    static Offre versMessage(hai704i.hotel.serveur.domaine.Offre o) {
        Sejour s = o.sejour();
        return Offre.newBuilder()
                .setIdOffre(o.id())
                .setTypeChambre(o.chambre().type())
                .setNbLits(o.chambre().lits())
                .setSejour(hai704i.hotel.contrat.v1.Sejour.newBuilder()
                        .setDateArrivee(s.arrivee().toString())     // ISO 8601 : « 2026-12-20 »
                        .setDateDepart(s.depart().toString())
                        .setNbPersonnes(s.personnes()))
                .setNuits(s.nuits())
                .setPrixNuitCentimes(o.prixNuitCentimes())          // centimes, entiers
                .setPrixSejourCentimes(o.prixSejourCentimes())
                .setPhotoDisponible(o.chambre().photo())
                .build();
    }

    static ObtenirPhotoReponse versMessage(PhotoChambre p) {
        return ObtenirPhotoReponse.newBuilder()
                .setContenu(ByteString.copyFrom(p.contenu()))      // octets bruts, pas de base64
                .setTypeMedia(p.typeMedia())
                .build();
    }
}
