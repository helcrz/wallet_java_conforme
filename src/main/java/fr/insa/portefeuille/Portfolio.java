package fr.insa.portefeuille;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY,
        getterVisibility = JsonAutoDetect.Visibility.NONE, isGetterVisibility = JsonAutoDetect.Visibility.NONE)
public final class Portfolio {
    private final String name, currency;
    private final BigDecimal initialCash;
    private BigDecimal cash;
    private final Profile profile;
    private final List<AssetPosition> assets;
    private final List<Trade> trades;

    public enum Profile {
        PRUDENT("Prudent", .10, .25), EQUILIBRE("Équilibré", .20, .40), DYNAMIQUE("Dynamique", .30, .60);
        final double volatilityLimit, weightLimit;
        private final String label;
        Profile(String label, double vol, double weight) {
            this.label = label; volatilityLimit = vol; weightLimit = weight;
        }
        @Override public String toString() { return label; }
    }
    public record Trade(String date, String priceDate, String symbol, boolean purchase,
                        BigDecimal quantity, BigDecimal price) {
        public Trade {
            LocalDate.parse(date);
            if (priceDate.contains("T")) Instant.parse(priceDate);
            else LocalDate.parse(priceDate);
            Objects.requireNonNull(symbol);
            AssetPosition.positive(quantity, "Quantité");
            AssetPosition.positive(price, "Cours");
        }
    }

    @JsonCreator
    public Portfolio(@JsonProperty("name") String name, @JsonProperty("currency") String currency,
                     @JsonProperty("initialCash") BigDecimal initialCash, @JsonProperty("cash") BigDecimal cash,
                     @JsonProperty("profile") Profile profile, @JsonProperty("assets") List<AssetPosition> assets,
                     @JsonProperty("trades") List<Trade> trades) {
        if (name == null || name.isBlank() || cash == null || cash.signum() < 0)
            throw new IllegalArgumentException("Portefeuille invalide.");
        validateCurrency(currency);
        AssetPosition.positive(initialCash, "Capital initial");
        this.name = name;
        this.currency = currency;
        this.initialCash = initialCash;
        this.cash = cash;
        this.profile = Objects.requireNonNull(profile);
        this.assets = new ArrayList<>(copyAssets(assets));
        this.trades = new ArrayList<>(List.copyOf(trades));
        if (this.assets.stream().map(AssetPosition::symbol).distinct().count() != this.assets.size())
            throw new IllegalArgumentException("Position en double.");
        if (this.assets.stream().anyMatch(asset -> !currency.equals(asset.currency())))
            throw new IllegalArgumentException("Toutes les positions doivent être dans la devise du portefeuille.");
    }

    static void validateCurrency(String currency) {
        if (!"USD".equals(currency) && !"EUR".equals(currency))
            throw new IllegalArgumentException("Devise du portefeuille non prise en charge : " + currency);
    }

    public static Portfolio create(String name, BigDecimal capital) {
        return create(name, capital, "USD");
    }

    public static Portfolio create(String name, BigDecimal capital, String currency) {
        return new Portfolio(name, currency, capital, capital, Profile.EQUILIBRE, List.of(), List.of());
    }

    public String name() { return name; }
    public String currency() { return currency; }
    public BigDecimal initialCash() { return initialCash; }
    public BigDecimal cash() { return cash; }
    public Profile profile() { return profile; }
    public List<AssetPosition> assets() { return copyAssets(assets); }
    public List<Trade> trades() { return List.copyOf(trades); }
    public double getCash() { return cash.doubleValue(); }

    public Optional<AssetPosition> find(String symbol) {
        return assets.stream().filter(asset -> asset.symbol().equals(symbol)).findFirst().map(AssetPosition::copy);
    }

    /** Renvoie une copie de la position détenue, ou null si le titre est absent. */
    public AssetPosition findAsset(String symbol) {
        return find(MarketDataApi.symbol(symbol)).orElse(null);
    }

    public void updateCash(double amount) {
        updateCash(AssetPosition.decimal(amount, "Variation des liquidités"));
    }

    private void updateCash(BigDecimal amount) {
        BigDecimal balance = cash.add(amount);
        if (balance.signum() < 0) throw new IllegalArgumentException("Liquidités insuffisantes.");
        cash = balance;
    }

    public void debitCash(double amount) {
        AssetPosition.validatePositive(amount, "Montant");
        updateCash(BigDecimal.valueOf(amount).negate());
    }

    public void addOrIncreasePosition(String symbol, double amount, double price) {
        String ticker = MarketDataApi.symbol(symbol);
        addOrIncreasePosition(ticker, ticker, "Action",
                AssetPosition.decimal(amount, "Quantité"), AssetPosition.decimal(price, "Cours"));
    }

    public double getTotalValue(Map<String, Double> prices) {
        var values = new ArrayList<BigDecimal>(assets.size());
        for (var position : assets) {
            Double price = prices.get(position.symbol());
            if (price == null) throw new IllegalArgumentException("Cours manquant pour " + position.symbol());
            AssetPosition.validatePositive(price, "Cours");
            values.add(position.value(BigDecimal.valueOf(price)));
        }
        return totalValue(values).doubleValue();
    }

    BigDecimal totalValue(Collection<BigDecimal> values) {
        BigDecimal total = cash;
        for (BigDecimal value : values) total = total.add(value);
        return total;
    }

    public Portfolio withProfile(Profile next) {
        return new Portfolio(name, currency, initialCash, cash, next, assets, trades);
    }

    Portfolio copy() {
        return withProfile(profile);
    }

    Portfolio transact(MarketDataApi.Series series, BigDecimal amount, boolean purchase) {
        if (!currency.equals(series.currency()))
            throw new IllegalArgumentException("Cours et portefeuille dans des devises différentes.");
        return transact(series.symbol(), series.name(), series.type(), amount, series.price(), series.priceStamp(), purchase);
    }

    Portfolio transact(String symbol, BigDecimal amount, BigDecimal price, boolean purchase) {
        String ticker = MarketDataApi.symbol(symbol);
        return transact(ticker, ticker, "Action", amount, price, LocalDate.now().toString(), purchase);
    }

    private Portfolio transact(String symbol, String name, String type, BigDecimal amount, BigDecimal price,
                               String priceDate, boolean purchase) {
        AssetPosition.positive(amount, "Quantité");
        AssetPosition.positive(price, "Cours");
        BigDecimal cost = amount.multiply(price);
        // Le service publie cette copie uniquement après validation et sauvegarde.
        Portfolio next = copy();
        if (purchase) {
            next.updateCash(cost.negate());
            next.addOrIncreasePosition(symbol, name, type, amount, price);
        } else {
            next.reducePosition(symbol, amount);
            next.updateCash(cost);
        }
        next.trades.add(new Trade(LocalDate.now().toString(), priceDate, symbol, purchase, amount, price));
        return next;
    }

    private void addOrIncreasePosition(String symbol, String name, String type, BigDecimal amount, BigDecimal price) {
        int index = positionIndex(symbol);
        if (index < 0) assets.add(new AssetPosition(symbol, name, type, currency, amount, price));
        else assets.get(index).addQuantity(amount, price);
    }

    private void reducePosition(String symbol, BigDecimal amount) {
        int index = positionIndex(symbol);
        if (index < 0) throw new IllegalArgumentException("Aucune position à vendre.");
        AssetPosition position = assets.get(index);
        BigDecimal remaining = position.quantity().subtract(amount);
        if (remaining.signum() < 0) throw new IllegalArgumentException("Quantité détenue insuffisante.");
        if (remaining.signum() == 0) assets.remove(index);
        else assets.set(index, position.withQuantity(remaining));
    }

    private int positionIndex(String symbol) {
        for (int i = 0; i < assets.size(); i++) {
            if (assets.get(i).symbol().equals(symbol)) return i;
        }
        return -1;
    }

    private static List<AssetPosition> copyAssets(List<AssetPosition> positions) {
        return positions.stream().map(AssetPosition::copy).toList();
    }

    @Override public boolean equals(Object other) {
        return other instanceof Portfolio portfolio && name.equals(portfolio.name)
                && currency.equals(portfolio.currency) && initialCash.equals(portfolio.initialCash)
                && cash.equals(portfolio.cash) && profile == portfolio.profile
                && assets.equals(portfolio.assets) && trades.equals(portfolio.trades);
    }

    @Override public int hashCode() {
        return Objects.hash(name, currency, initialCash, cash, profile, assets, trades);
    }
}
