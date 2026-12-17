package hai704i.comparateur.gui;

import hai704i.comparateur.metier.Offre;
import java.util.ArrayList;
import java.util.List;
import javax.swing.table.AbstractTableModel;

/** Le modèle du tableau des offres. Toujours manipulé depuis le fil graphique (EDT). */
class OffresTableModel extends AbstractTableModel {

    private static final String[] COLONNES = {"Rang", "Prix du séjour", "Hôtel", "Étoiles", "Chambre", "Lits", "Nuits", "Agence"};

    private final List<Offre> offres = new ArrayList<>();
    /** Vrai une fois le classement final posé : la colonne « Rang » a alors un sens. */
    private boolean classe;

    void ajouter(Offre o) {
        offres.add(o);
        fireTableRowsInserted(offres.size() - 1, offres.size() - 1);
    }

    void remplacerParClassement(List<Offre> classement) {
        offres.clear();
        offres.addAll(classement);
        classe = true;
        fireTableDataChanged();
    }

    void vider() {
        offres.clear();
        classe = false;
        fireTableDataChanged();
    }

    Offre offre(int ligne) {
        return offres.get(ligne);
    }

    @Override
    public int getRowCount() {
        return offres.size();
    }

    @Override
    public int getColumnCount() {
        return COLONNES.length;
    }

    @Override
    public String getColumnName(int c) {
        return COLONNES[c];
    }

    @Override
    public Object getValueAt(int ligne, int colonne) {
        Offre o = offres.get(ligne);
        return switch (colonne) {
            case 0 -> classe ? String.valueOf(ligne + 1) : "…";
            case 1 -> o.prixTexte();
            case 2 -> o.hotel();
            case 3 -> o.etoilesTexte();
            case 4 -> o.chambre();
            case 5 -> o.lits();
            case 6 -> o.nuits();
            default -> o.agence();
        };
    }
}
