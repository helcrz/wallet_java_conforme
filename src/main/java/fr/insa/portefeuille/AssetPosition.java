package fr.insa.portefeuille;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY,
        getterVisibility = JsonAutoDetect.Visibility.NONE, isGetterVisibility = JsonAutoDetect.Visibility.NONE)
public final class AssetPosition {
    static final MathContext PRECISION = MathContext.DECIMAL128;

    private final String symbol, name, type, currency;
    private BigDecimal quantity;
    private BigDecimal averageBuyPrice;

    @JsonCreator
    public AssetPosition(@JsonProperty("symbol") String symbol, @JsonProperty("name") String name,
                         @JsonProperty("type") String type, @JsonProperty("currency") String currency,
                         @JsonProperty("quantity") BigDecimal quantity,
                         @JsonProperty("averageBuyPrice") BigDecimal averageBuyPrice) {
        if (symbol == null || symbol.isBlank() || name == null || name.isBlank() || type == null || type.isBlank()) {
            throw new IllegalArgumentException("Description de position invalide.");
        }
        Portfolio.validateCurrency(currency);
        positive(quantity, "Quantité");
        positive(averageBuyPrice, "Prix moyen");
        this.symbol = symbol;
        this.name = name;
        this.type = type;
        this.currency = currency;
        this.quantity = quantity;
        this.averageBuyPrice = averageBuyPrice;
    }

    static void positive(BigDecimal value, String label) {
        if (value == null || value.signum() <= 0 || !Double.isFinite(value.doubleValue())
                || value.doubleValue() == 0)
            throw new IllegalArgumentException(label + " : une valeur strictement positive est requise.");
    }

    static BigDecimal decimal(double value, String label) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException(label + " : une valeur finie est requise.");
        return BigDecimal.valueOf(value);
    }

    public static void validatePositive(double value, String label) {
        positive(decimal(value, label), label);
    }

    public String symbol() { return symbol; }
    public String name() { return name; }
    public String type() { return type; }
    public String currency() { return currency; }
    public BigDecimal quantity() { return quantity; }
    public BigDecimal averageBuyPrice() { return averageBuyPrice; }
    public String getSymbol() { return symbol; }

    public BigDecimal cost() { return quantity.multiply(averageBuyPrice); }
    public BigDecimal value(BigDecimal price) { return quantity.multiply(price); }
    public BigDecimal profit(BigDecimal price) { return value(price).subtract(cost()); }

    public double getCurrentValue(double price) {
        validatePositive(price, "Cours");
        return value(BigDecimal.valueOf(price)).doubleValue();
    }

    public double getProfitLoss(double price) {
        validatePositive(price, "Cours");
        return profit(BigDecimal.valueOf(price)).doubleValue();
    }

    public void addQuantity(double amount, double price) {
        addQuantity(decimal(amount, "Quantité"), decimal(price, "Cours"));
    }

    void addQuantity(BigDecimal amount, BigDecimal price) {
        positive(amount, "Quantité");
        positive(price, "Cours");
        BigDecimal total = quantity.add(amount);
        positive(total, "Quantité totale");
        averageBuyPrice = cost().add(amount.multiply(price)).divide(total, PRECISION);
        quantity = total;
    }

    AssetPosition withQuantity(BigDecimal amount) {
        return new AssetPosition(symbol, name, type, currency, amount, averageBuyPrice);
    }

    AssetPosition copy() {
        return withQuantity(quantity);
    }

    @Override public boolean equals(Object other) {
        return other instanceof AssetPosition position
                && symbol.equals(position.symbol) && name.equals(position.name) && type.equals(position.type)
                && currency.equals(position.currency) && quantity.equals(position.quantity)
                && averageBuyPrice.equals(position.averageBuyPrice);
    }

    @Override public int hashCode() {
        return Objects.hash(symbol, name, type, currency, quantity, averageBuyPrice);
    }
}
