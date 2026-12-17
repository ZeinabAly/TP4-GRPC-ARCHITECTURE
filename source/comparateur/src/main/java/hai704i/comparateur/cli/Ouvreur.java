package hai704i.comparateur.cli;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Path;

/** Ouvre un fichier avec l'application du système (visionneuse d'images) quand c'est possible. */
public interface Ouvreur {

    /** @return vrai si le fichier a été ouvert ; faux si l'environnement ne le permet pas (serveur, SSH...) */
    boolean ouvrir(Path fichier);

    static Ouvreur systeme() {
        return fichier -> {
            if (GraphicsEnvironment.isHeadless() || !Desktop.isDesktopSupported()
                    || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                return false;
            }
            try {
                Desktop.getDesktop().open(fichier.toFile());
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        };
    }
}
