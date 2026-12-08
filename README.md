# Atelier portefeuille — version de la présentation

Simulateur JavaFX d’achats et de ventes fictifs, d’analyse du risque et d’optimisation de portefeuille. Cette version suit la [présentation](docs/Presentation_java_1.pdf) et le [bilan de première partie](docs/Bilan_premiere_partie_FINAL_v2.pdf). L’application utilise Java 25 et Maven.

## Lancer sur ce poste

Sous Windows, ouvrir `lancer.bat` et choisir **1** pour la démonstration en EUR, **2** pour Alpha Vantage ou **3** pour Alpaca. Le lanceur demande les identifiants du fournisseur choisi. Pour changer de mode, fermer l’application et relancer `lancer.bat`.

Pour lancer directement depuis PowerShell, exécuter cette commande dans le dossier du projet.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 javafx:run
```

Le script utilise le JDK 25 et Maven de `.tools`. Sur un autre poste équipé d’un JDK 25 et de Maven 3.9, lancer `mvn javafx:run`. Maven télécharge les dépendances lors du premier lancement. Le fichier JAR produit par `package` contient le code et les ressources du projet. Le lanceur Maven fournit JavaFX et les bibliothèques à l’exécution.

### Choisir une action ou un ETF

Dans **Marché et ordres**, cliquer sur **Choisir un titre** pour parcourir la liste ou la filtrer par nom ou symbole. Sélectionner une ligne puis cliquer sur **Sélectionner** pour consulter son cours. Le titre choisi est repris dans l’aperçu, l’achat et la vente. La saisie directe par symbole reste disponible.

En mode Alpaca, le catalogue comprend les titres américains actifs et négociables hors OTC. La disponibilité d’une transaction récente dépend du flux IEX. Alpha Vantage fournit sa liste de cotations américaines actives, et le mode démonstration présente les cinq titres simulés. Le catalogue est chargé à la demande et conservé en mémoire pour la journée.

### Rejouer la diapositive 10

1. Choisir le mode **1** et créer le portefeuille avec le capital proposé de **10 000 €**. Le mode utilise cinq historiques fictifs de 100 séances.
2. Ouvrir **Marché et ordres**. Le symbole **MSFT** et la quantité **5** sont préremplis. **Consulter le cours** affiche la clôture fictive fixée à **400 €**.
3. Cliquer sur **Étudier l’achat**. L’aperçu indique **8 000 €** de liquidités après achat, une hausse du poids de MSFT de **0 % à 20 %** et la variation de la volatilité du portefeuille. Il affiche la tendance du titre sur cinq séances. Le portefeuille enregistré est inchangé pendant l’étude.
4. Cliquer sur **Acheter**. Dans **Portefeuille**, vérifier **8 000 €** de liquidités, **2 000 €** en titres et **10 000 €** de valeur totale. Le **Journal** conserve l’achat simulé.
5. Dans **Analyse**, calculer les indicateurs. Dans **Markowitz**, essayer `MSFT, SPY, TLT` avec un plafond de 60 %. Un achat de SPY permet aussi d’observer une corrélation entre positions dans l’onglet Analyse.

Après avoir rejoué uniquement l’achat de la diapositive, une vente des cinq titres MSFT au même cours fictif rétablit les liquidités de départ. Le journal conserve les deux opérations.

### Cours pendant la séance avec Alpaca

Un compte **Alpaca Paper** avec l’offre **Basic** donne accès aux transactions en temps réel de la place américaine IEX pour les actions et ETF américains. Créer une paire de clés dans le tableau de bord Alpaca, puis lancer l’application dans le même terminal PowerShell. [Accès et authentification](https://docs.alpaca.markets/us/docs/about-market-data-api)

```powershell
$env:APCA_API_KEY_ID = Read-Host 'Identifiant API Alpaca'
$env:APCA_API_SECRET_KEY = [System.Net.NetworkCredential]::new('', (Read-Host 'Secret Alpaca' -AsSecureString)).Password
powershell -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 javafx:run
```

Dans **Marché et ordres**, saisir par exemple `AAPL` et cliquer sur **Consulter le cours**. Pendant que cet onglet affiche le titre, le suivi interroge IEX toutes les 15 secondes. L’heure affichée est celle de la transaction, convertie à l’heure de Paris. En dehors de la séance ou pour un titre peu échangé, le dernier échange peut être ancien. Un ordre simulé demande son propre prix au fournisseur et enregistre l’horodatage exact. Le bouton **Actualiser les cours** met à jour les positions détenues. [Dernière transaction IEX](https://docs.alpaca.markets/us/reference/stocklatesttradesingle-1)

Les graphiques et le calcul de risque utilisent jusqu’à 100 clôtures de séances antérieures, chargées une fois par jour et par titre. Au lancement direct, une clé Alpha Vantage a priorité sur les identifiants Alpaca. Les symboles hors du petit catalogue de métadonnées sont regroupés sous « Titre US » dans la répartition par type. [Historique des cours](https://docs.alpaca.markets/us/reference/stockbarsingle-1)

### Clôtures quotidiennes avec Alpha Vantage

Définir la clé dans la session PowerShell qui lance l’application :

```powershell
$env:ALPHAVANTAGE_API_KEY = 'votre-cle'
powershell -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 javafx:run
```

Le client cherche une correspondance exacte avec `SYMBOL_SEARCH`, vérifie la devise et le type, puis charge `TIME_SERIES_DAILY` en format compact. La dernière clôture datée sert de prix aux transactions simulées. Une première consultation utilise deux requêtes. L’historique est conservé en mémoire pour la journée et les boutons d’actualisation permettent de le renouveler. Les erreurs réseau, le quota ou un prix invalide interrompent l’opération. Les clôtures brutes peuvent présenter des sauts liés aux divisions d’actions et excluent les dividendes. [Documentation Alpha Vantage](https://www.alphavantage.co/documentation/#daily)

La démonstration en EUR et le portefeuille aux cours de marché en USD disposent de sauvegardes distinctes, `~/.wallet-java-conforme/demo-eur.json` et `~/.wallet-java-conforme/portefeuille-usd.json`. Les cours fictifs en EUR et les cotations en USD sont valorisés chacun dans leur devise. Chaque modification est écrite dans un fichier temporaire puis publiée par remplacement atomique. Le verrou empêche deux instances d’écrire simultanément dans le même portefeuille. Une sauvegarde illisible est signalée à l’ouverture.

## Architecture retenue

Les sept classes principales reprennent le diagramme UML du bilan, section 5.2. La présentation, diapositive 4, nomme aussi le dépôt de sauvegarde `PortfolioRepository`. Le fichier `rapport_portefeuille.tex` conserve le rapport technique du projet d’origine. Les deux PDF dans `docs/` servent de référence pour cette version.

| Classe | Méthodes du diagramme ou responsabilité |
|---|---|
| `MainApp` | `main`, `initialize`, `openDashboard` |
| `DashboardController` | `displayPortfolio`, `buyAsset`, `sellAsset`, `displayAnalysis` |
| `AssetPosition` | `getCurrentValue`, `getProfitLoss`, `addQuantity` |
| `Portfolio` | `findAsset`, `updateCash`, `getTotalValue` |
| `PortfolioService` | `buyAsset`, `sellAsset`, `analyzePurchase` |
| `MarketDataApi` | `getLatestPrice`, `getHistoricalPrices`, `parseResponse` |
| `AnalysisService` | `calculateReturns`, `calculateVolatility`, `calculateCorrelation`, `calculateAllocation`, `compareBeforeAfter`, `optimizeAllocation` |
| `PortfolioRepository` | Chargement JSON, verrou et sauvegarde atomique |

Les signatures du prototype acceptent des `double`. Les opérations monétaires de l’application utilisent `BigDecimal`, et les méthodes d’achat et de vente de `PortfolioService` acceptent aussi une quantité décimale. Le service construit un nouvel état, le sauvegarde, puis le rend visible à l’interface. Les méthodes d’analyse sans paramètres utilisent l’échantillon historique et les valorisations fournis au constructeur. Les tableaux de poids suivent l’ordre des titres dans cet échantillon.

Un achat recalcule le coût moyen pondéré. Une vente conserve le prix moyen des titres restants. Liquider une position la retire du portefeuille et conserve sa trace au journal. Les frais, la fiscalité et les intérêts sur les liquidités sont supposés nuls.

## Lecture des résultats

- **Performance depuis la création** = (valeur courante − capital initial) / capital initial. La valeur courante inclut les liquidités. Le gain total comprend donc les gains réalisés et latents.
- **Risque**. Pour chaque titre, le rendement simple est le rapport entre deux clôtures successives moins un. Deux titres sont comparés uniquement sur des intervalles ayant les mêmes dates de début et de fin, consécutives dans chaque série. Deux observations communes au minimum sont nécessaires. La covariance empirique est divisée par `T − 1`.
- **Annualisation**. Pour des poids actuels `w`, le rendement moyen annualisé vaut `252 × wᵀμ` et la volatilité `√(252 × wᵀΣw)`. Les liquidités portent un rendement et une variance nuls. Le Sharpe utilise un taux sans risque de 0 %. Un écart-type nul rend la corrélation ou le Sharpe concerné indéfini.
- **Courbe de valeur**. Chaque point revalorise les quantités et liquidités actuelles aux cours de la date. C’est un scénario historique à composition fixe. Le journal retrace les opérations effectivement simulées.
- **Profils**. Les seuils indicatifs de volatilité annuelle sont de 10 %, 20 % et 30 % pour les profils prudent, équilibré et dynamique. Le risque est faible jusqu’à la moitié du seuil, modéré jusqu’au seuil et élevé au-delà. Les repères de concentration sont de 25 %, 40 % et 60 %. Une corrélation supérieure à 0,80 déclenche une remarque sur la diversification.
- **Markowitz**. ojAlgo minimise `wᵀΣw` sous les contraintes `Σwᵢ = 1`, `0 ≤ wᵢ ≤ plafond` et, si renseigné, `252 × wᵀμ ≥ cible`. L’allocation théorique investit tout le capital dans les titres choisis. Les poids actuels affichés utilisent le capital total, liquidités comprises. Le calcul laisse à l’utilisateur la décision d’effectuer une simulation d’ordre.

## Compiler et tester

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 test
powershell -NoProfile -ExecutionPolicy Bypass -File .\maven.ps1 '-Dwallet.ui=true' package
```

La première commande exécute les tests métier et ceux des fournisseurs sur un serveur HTTP local. La seconde inclut le parcours JavaFX et requiert une session graphique. Les cas E1 à E4 du bilan sont vérifiés avec les cours fournis au prototype. Les rapports JUnit sont produits dans `target/surefire-reports`. Les tests utilisent des portefeuilles temporaires.
