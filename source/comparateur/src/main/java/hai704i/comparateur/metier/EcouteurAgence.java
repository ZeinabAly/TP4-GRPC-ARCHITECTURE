package hai704i.comparateur.metier;

/** Ce que UNE agence envoie pendant une recherche, au fil de l'eau (couche cliente -> métier). */
public interface EcouteurAgence {

    void offre(Offre offre);

    void hotelEnEchec(Incident incident);

    void bilan(int hotelsInterroges, int hotelsAyantRepondu);
}
