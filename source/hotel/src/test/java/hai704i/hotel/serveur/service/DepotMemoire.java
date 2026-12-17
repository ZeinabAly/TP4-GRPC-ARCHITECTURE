package hai704i.hotel.serveur.service;

import hai704i.hotel.serveur.depot.ReservationDepot;
import hai704i.hotel.serveur.domaine.Reservation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Un dépôt en mémoire pour tester le métier SANS base ni réseau. */
public class DepotMemoire implements ReservationDepot {

    private final List<Reservation> reservations = new ArrayList<>();
    /** Pause artificielle dans chevauche() : élargit la fenêtre de course pour le test de concurrence. */
    private final long pauseMs;

    public DepotMemoire() {
        this(0);
    }

    public DepotMemoire(long pauseMs) {
        this.pauseMs = pauseMs;
    }

    @Override
    public synchronized Optional<Reservation> parCle(String agenceId, String cle) {
        return reservations.stream().filter(r -> r.agenceId().equals(agenceId) && r.cle().equals(cle)).findFirst();
    }

    @Override
    public boolean chevauche(String chambreId, LocalDate arrivee, LocalDate depart) {
        boolean pris;
        synchronized (this) {
            pris = reservations.stream().anyMatch(r -> r.chambreId().equals(chambreId)
                    && r.sejour().arrivee().isBefore(depart) && r.sejour().depart().isAfter(arrivee));
        }
        if (pauseMs > 0) {
            try {
                Thread.sleep(pauseMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return pris;
    }

    @Override
    public synchronized Reservation enregistrer(Reservation reservation) {
        reservations.add(reservation);
        return reservation;
    }

    @Override
    public synchronized long compter() {
        return reservations.size();
    }
}
