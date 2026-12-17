package hai704i.comparateur.metier;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Les prix circulent en CENTIMES (entiers) ; on ne les met en forme qu'à l'affichage. */
public final class Montants {

    private Montants() {
    }

    /** 27000 -> « 270,00 EUR » (espace ordinaire et virgule, quelle que soit la console). */
    public static String euros(long centimes) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRANCE);
        symboles.setGroupingSeparator(' ');
        symboles.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.00", symboles).format(BigDecimal.valueOf(centimes, 2)) + " EUR";
    }

    /** « 250 » ou « 250,50 » -> centimes ; lève IllegalArgumentException si illisible ou non positif. */
    public static long centimes(String euros) {
        try {
            BigDecimal v = new BigDecimal(euros.strip().replace(',', '.').replace(" ", ""));
            if (v.signum() <= 0) {
                throw new IllegalArgumentException("le prix doit être strictement positif");
            }
            return v.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("prix illisible : '" + euros + "'");
        }
    }
}
