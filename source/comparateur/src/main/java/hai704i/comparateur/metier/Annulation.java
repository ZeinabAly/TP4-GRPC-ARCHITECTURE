package hai704i.comparateur.metier;

/**
 * Le signal « j'abandonne » d'une recherche. Le métier l'active ; la couche gRPC, qui sait annuler un
 * appel en cours, s'y abonne avec {@link #surAnnulation(Runnable)}.
 */
public final class Annulation {

    private volatile boolean annulee;
    private volatile Runnable action;

    public void annuler() {
        annulee = true;
        Runnable a = action;
        if (a != null) {
            a.run();
        }
    }

    public boolean estAnnulee() {
        return annulee;
    }

    /** Enregistre l'action à lancer à l'annulation ; la lance aussitôt si c'est déjà fait. */
    public void surAnnulation(Runnable a) {
        action = a;
        if (annulee) {
            a.run();
        }
    }
}
