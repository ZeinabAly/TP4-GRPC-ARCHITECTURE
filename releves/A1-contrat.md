A1 - Le contrat de l'hôtel (`hotel.proto`)

**Paquets.** `package hai704i.hotel.v1` : espace de noms **sur le fil** (`/hai704i.hotel.v1.Hotel/Rechercher`),
le `v1` permet une v2 côte à côte. `java_package hai704i.hotel.contrat.v1` : n'affecte que les classes Java
engendrées, jamais le fil.

**Une méthode = sa requête + sa réponse** (jamais un message partagé) : on peut faire évoluer l'une sans toucher les autres.

| Méthode | Mode | Pourquoi |
|---|---|---|
| Rechercher | unaire | une demande, une liste bornée de chambres d'un seul hôtel |
| Consulter | unaire | une offre |
| ObtenirPhoto | unaire | binaire à part : on ne transporte l'image que si on la veut |
| Reserver | unaire | une décision atomique ; rejouable grâce à la clé |

**Choix de types :**
- *Prix* : `int64` en **centimes d'euro**. Jamais `float`/`double` (0,1+0,2 ≠ 0,3). Devise fixée par le contrat (EUR).
- *Dates* : `string` ISO 8601 (`2026-12-20`) : dates civiles sans fuseau, lisibles dans Postman. `Timestamp` serait
  faux (une date d'arrivée n'est pas un instant).
- *Séjour* : message `Sejour(arrivee, depart, nb_personnes)` réutilisé tel quel dans offre et requête.
- *Photo* : `bytes` + `type_media` (`image/jpeg`). Pas de base64 en chaîne : +33 % de volume et un encodage/décodage
  inutile. Postman l'affiche en base64 parce que **JSON** ne sait pas représenter des octets : c'est son affichage, pas le fil.
- *Présence explicite* : `optional int64 prix_max_centimes`. Sans `optional`, « pas de plafond » et « plafond 0 »
  seraient indiscernables (0 est la valeur par défaut proto3). Les autres champs n'en ont pas besoin.
- Les enums ont une valeur `…_UNSPECIFIED = 0` (jamais envoyée volontairement).

**Ne circule pas dans les messages** : identité/secret de l'agence (métadonnées) ; prix de base et pourcentage du
tarif partenaire (secret commercial : seul le prix final sort) ; deadline (posée par l'appelant sur l'appel).



### A1.2 - Métadonnées

| Clé | Contenu | Pourquoi en métadonnées |
|---|---|---|
| `x-agence-id` | identité de l'agence | concerne **l'appel**, pas la requête métier ; un intercepteur la lit une fois pour toutes les méthodes, sans polluer chaque message |
| `x-agence-secret` | secret | idem ; jamais journalisé |


### Situation -> statut -> réaction du client

| Situation (hôtel) | Statut | Réaction de l'agence | Pourquoi pas le voisin |
|---|---|---|---|
| id ou secret absent/faux | `UNAUTHENTICATED` | ne pas réessayer ; signaler « identité refusée » (agence mal configurée) | pas `PERMISSION_DENIED` : ici l'hôtel ne sait pas **qui** appelle |
| agence connue, opération non permise | `PERMISSION_DENIED` | ne pas réessayer ; « non autorisée » | pas `UNAUTHENTICATED` : l'identité est bonne, c'est le droit qui manque |
| dates incohérentes, personnes ≤ 0, clé vide, clé déjà utilisée pour une autre demande | `INVALID_ARGUMENT` | corriger la demande | la demande est mal formée **quel que soit l'état** du système (≠ `FAILED_PRECONDITION`) |
| offre inconnue ou plus libre (identifiant bien formé) ; photo absente | `NOT_FOUND` | proposer une nouvelle recherche | pas `INVALID_ARGUMENT` : l'identifiant est bien formé, c'est la ressource qui manque (un identifiant illisible, lui, est `INVALID_ARGUMENT`) |
| chambre déjà réservée pour ces nuits | `ABORTED` | relancer une recherche (conflit d'état) | pas `ALREADY_EXISTS` : ce n'est pas la création d'une ressource déjà là ; c'est un conflit de concurrence |
| bug interne de l'hôtel | `INTERNAL` | ne pas détailler ; incident « erreur hôtel » | message volontairement générique : pas de fuite |
| hôtel arrêté (côté **client** : canal) | `UNAVAILABLE` | incident « injoignable » ; réessayer plus tard seulement si idempotent | produit par le transport, pas par l'hôtel |
| pas de réponse dans la deadline (côté client) | `DEADLINE_EXCEEDED` | incident « trop lent » ; **résultat incertain** pour une réservation | ≠ `UNAVAILABLE` : l'hôtel existe mais n'a pas répondu à temps |

Une recherche sans résultat n'est **pas** une erreur : réponse OK, liste vide.

### Rejeu d'une réservation
Le comparateur crée **une clé** (UUID) par demande de réservation, la même pour tout renvoi. L'agence la transmet
telle quelle à l'hôtel. L'hôtel la stocke avec la réservation (`agence|clé`, contrainte d'unicité en base H2) : même clé
-> même référence (`rejeu=true`), aucune seconde chambre prise. Même clé avec une demande **différente** -> `INVALID_ARGUMENT`.
Voir test `ServiceHotelTest` (17 tests exécutés) et le test de concurrence : sans `synchronized` sur `reserver`,
la mutation donne 6 réservations pour la même chambre ; avec, une seule.


