# TP4 gRPC — hôtels, agences, comparateur (HAI704I)

Trois sortes de processus, qui ne partagent que des **contrats** `.proto` :

```
comparateur  ==>  agence(s)  -->  hôtel(s)
 (client)      (serveur ET client)   (serveur gRPC, JPA/H2)
```

| Module | Rôle | Dépend de |
|---|---|---|
| `contrat-hotel` | `hotel.proto` + code engendré | — |
| `contrat-agence` | `agence.proto` + code engendré | — |
| `hotel` | serveur hôtel (Spring Boot, JPA/H2) | contrat-hotel |
| `agence` | serveur pour le comparateur, client des hôtels | contrat-agence, contrat-hotel |
| `comparateur` | client : console (CLI) et fenêtre Swing | contrat-agence |

`hotel`, `agence` et `comparateur` ne dépendent jamais l'un de l'autre.

## Construire

Java 17+ et Maven. Depuis ce dossier :

```
mvn clean package
```

Maven construit les contrats d'abord (protoc est téléchargé par le plugin) puis les trois processus,
et exécute les tests. Les classes engendrées sont dans `target/` : ne pas les versionner ni les modifier.

## Lancer (depuis ce dossier)

| Processus | Port | Commande |
|---|---|---|
| Hôtel Peyrou | 9101 | `sh scripts/hotel-peyrou.sh` (Windows : `scripts\hotel-peyrou.bat`) |
| Hôtel Saint-Roch | 9102 | `scripts/hotel-saintroch.*` |
| Hôtel Lent (réponse après 4 s) | 9103 | `scripts/hotel-lent.*` |
| Agence Soleil (tarif 90 %/95 %) | 9201 | `scripts/agence-soleil.*` |
| Agence Horizon (105 %/100 %) | 9202 | `scripts/agence-horizon.*` |
| Agence Pirate (mauvais secret) | 9203 | `scripts/agence-pirate.*` |
| Agence Vitrine (recherche/consultation seulement) | 9204 | `scripts/agence-vitrine.*` |
| Comparateur console | — | `sh scripts/comparateur.sh` |
| Comparateur fenêtre | — | `sh scripts/comparateur.sh --gui` |

Sous Linux/macOS, `sh scripts/tout-lancer.sh` démarre 3 hôtels + 2 agences en arrière-plan
(logs dans `logs/`), `sh scripts/tout-arreter.sh` les arrête. Laissez ~15 s de démarrage.
Chaque hôtel/agence = un fichier de `config/` : ports, chambres, partenaires, secrets, tarifs,
délais. **Ajouter un hôtel ne demande aucune recompilation.**

Comparateur avec toutes les agences de démonstration (dont une absente) :
`sh scripts/comparateur.sh --config=config/comparateur-complet.properties`

Windows : si le chemin du projet est long ou contient des espaces, déplacez-le (ex. `C:\tp4`).
Les accents s'affichent grâce à `chcp 65001` (déjà dans les `.bat`).

## Scénarios à montrer

1. **Deux prix pour la même chambre** : lancer 3 hôtels + soleil + horizon, `chercher` : chaque chambre
   apparaît deux fois, une par agence.
2. **Hôtel lent** : Hôtel Lent répond en 4 s, plus que `delai-hotel=2s` de l'agence → ses offres
   manquent, l'incident « trop lent » est nommé ; les autres offres arrivent d'abord.
3. **Hôtel arrêté** : tuer l'hôtel Saint-Roch, relancer `chercher` → incident « injoignable ».
4. **Agence absente** : comparateur-complet (agence « fantome ») → les autres agences répondent.
5. **Identité** : agence-pirate (secret faux) → incidents « identité refusée » ; agence-vitrine
   puis `reserver` → refus « non autorisée » (autre statut).
6. **Rejeu** : `reserver 1` puis `rejouer` → « REJEU reconnu », une seule réservation.
7. **Persistance** : arrêter/relancer un hôtel, `rejouer` encore → même référence.
   Repartir de zéro : supprimer le dossier `donnees/` hôtels arrêtés.
8. **Annulation** : bouton « Annuler la recherche » (ou fenêtre) pendant la recherche lente.

## Postman (A0 et tests des services)

Service public : `grpcb.in:443`, **TLS activé**, réflexion serveur. Pour nos services : `localhost:9101`
(hôtel) ou `localhost:9201` (agence), **TLS désactivé**, réflexion. Pour un hôtel, ajouter les
métadonnées `x-agence-id: agence-soleil` et `x-agence-secret: soleil-secret-demo`.
Voir `docs/GUIDE.md`, section A0.

## Contenu

`docs/GUIDE.md` (choix et réponses aux questions du sujet) · `docs/a7/` (évolution du contrat, avec
preuves) · `releves/` (relevés à produire, voir `releves/LISEZMOI.txt`) · `scripts/` · `config/`.
