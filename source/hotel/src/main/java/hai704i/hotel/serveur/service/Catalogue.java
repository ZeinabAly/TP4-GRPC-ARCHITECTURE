package hai704i.hotel.serveur.service;

import hai704i.hotel.serveur.domaine.Chambre;
import hai704i.hotel.serveur.domaine.InfoHotel;
import hai704i.hotel.serveur.domaine.PhotoChambre;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
  Ce que l'hôtel possède : son identité, ses chambres et leurs photos
 */
public class Catalogue {

    private final InfoHotel info;
    private final Map<String, Chambre> chambres = new LinkedHashMap<>();
    private final Map<String, PhotoChambre> photos;

    public Catalogue(InfoHotel info, List<Chambre> chambres, Map<String, PhotoChambre> photos) {
        this.info = info;
        for (Chambre c : chambres) {
            this.chambres.put(c.id(), c);
        }
        this.photos = Map.copyOf(photos);
    }

    public InfoHotel info() {
        return info;
    }

    public List<Chambre> chambres() {
        return List.copyOf(chambres.values());
    }

    public Optional<Chambre> chambre(String id) {
        return Optional.ofNullable(chambres.get(id));
    }

    public Optional<PhotoChambre> photo(String chambreId) {
        return Optional.ofNullable(photos.get(chambreId));
    }
}
