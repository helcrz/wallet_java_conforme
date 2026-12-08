package fr.insa.portefeuille;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;

public final class PortfolioService implements AutoCloseable {
    static final int TREND_SESSIONS = 5;
    private final MarketDataApi marketDataApi;
    private final AnalysisService analysisService = new AnalysisService();
    private final PortfolioRepository repository;
    private volatile Portfolio portfolio;

    public record View(Portfolio portfolio, Map<String,MarketDataApi.Series> market, AnalysisService.Valuation valuation) {}
    public record Report(AnalysisService.Sample sample, AnalysisService.Risk risk, List<String> advice,
                         NavigableMap<LocalDate,BigDecimal> historicalValues, AnalysisService.Matrix correlations) {}
    public record Scenario(AnalysisService.Result comparison, Report report, BigDecimal cashAfter,
                           double assetVolatility, double lastReturn, double recentReturn) {
        public AnalysisService.Valuation before() { return comparison.before(); }
        public AnalysisService.Valuation after() { return comparison.after(); }
        public AnalysisService.Risk riskBefore() { return comparison.riskBefore(); }
    }
    public record Proposal(AnalysisService.Sample sample, AnalysisService.Allocation allocation, Map<String,Double> actual) {}

    public PortfolioService(Path file, MarketDataApi api, Portfolio initial) throws IOException {
        marketDataApi = Objects.requireNonNull(api);
        requireCurrency(initial);
        repository = new PortfolioRepository(file);
        try {
            portfolio = repository.loadOrCreate(initial);
            requireCurrency(portfolio);
        } catch (IOException | RuntimeException e) {
            repository.closeAfterFailure(e);
            throw new IOException("Ouverture de " + file.toAbsolutePath() + " impossible. " + e.getMessage(), e);
        }
    }

    private void requireCurrency(Portfolio book) {
        if (!currency().equals(book.currency()))
            throw new IllegalArgumentException("La devise du portefeuille doit correspondre à celle des cours (" + currency() + ").");
    }

    private void commit(Portfolio next) throws IOException {
        repository.save(next);
        portfolio = next;
    }

    public Portfolio portfolio() { return portfolio.copy(); }
    public boolean demo() { return marketDataApi.demo(); }
    public boolean live() { return marketDataApi.live(); }
    public String currency() { return marketDataApi.currency(); }
    public List<MarketDataApi.Instrument> catalog() throws IOException { return marketDataApi.catalog(); }
    public synchronized void profile(Portfolio.Profile profile) throws IOException { commit(portfolio.withProfile(profile)); }
    public MarketDataApi.Series quote(String symbol) throws IOException { return marketDataApi.load(symbol, false); }
    public MarketDataApi.Series refreshQuote(String symbol) throws IOException { return marketDataApi.load(symbol, true); }

    public void buyAsset(String symbol, double quantity) throws IOException {
        buyAsset(symbol, AssetPosition.decimal(quantity, "Quantité"));
    }

    public void sellAsset(String symbol, double quantity) throws IOException {
        sellAsset(symbol, AssetPosition.decimal(quantity, "Quantité"));
    }

    public MarketDataApi.Series buyAsset(String symbol, BigDecimal quantity) throws IOException {
        return trade(symbol, quantity, true);
    }

    public MarketDataApi.Series sellAsset(String symbol, BigDecimal quantity) throws IOException {
        return trade(symbol, quantity, false);
    }

    /** Rejoue l'exemple du bilan avec un cours fourni dans la devise du portefeuille. */
    public void buyAsset(String symbol, double quantity, double price) {
        manualTrade(symbol, quantity, price, true);
    }

    public void sellAsset(String symbol, double quantity, double price) {
        manualTrade(symbol, quantity, price, false);
    }

    private synchronized void manualTrade(String symbol, double quantity, double price, boolean buy) {
        var amount = AssetPosition.decimal(quantity, "Quantité");
        var unitPrice = AssetPosition.decimal(price, "Cours");
        try {
            commit(portfolio.transact(symbol, amount, unitPrice, buy));
        } catch (IOException e) {
            throw new UncheckedIOException("Sauvegarde de la simulation impossible.", e);
        }
    }

    public synchronized MarketDataApi.Series trade(String symbol, BigDecimal quantity, boolean buy) throws IOException {
        AssetPosition.positive(quantity, "Quantité");
        var execution = quote(symbol);
        commit(portfolio.transact(execution, quantity, buy));
        return execution;
    }

    public View view(boolean refresh) throws IOException {
        Portfolio current = portfolio;
        var market = new LinkedHashMap<String,MarketDataApi.Series>();
        for (var asset : current.assets()) market.put(asset.symbol(), marketDataApi.load(asset.symbol(), refresh));
        return new View(current.copy(), Collections.unmodifiableMap(market), analysisService.value(current, market));
    }

    private Report report(AnalysisService.Sample sample, View view, AnalysisService.Risk risk) {
        var metrics = new AnalysisService(sample, view.valuation(), null, 1, null);
        return new Report(sample, risk, analysisService.recommendations(view.portfolio().profile(), view.valuation(), risk, sample),
                analysisService.historicalValues(view.portfolio(), view.market()), metrics.calculateCorrelation());
    }

    public Report report() throws IOException {
        var view = view(false);
        var sample = analysisService.sample(List.copyOf(view.market().values()));
        return report(sample, view, analysisService.risk(sample, view.valuation().weights()));
    }

    public Scenario preview(String symbol, BigDecimal amount) throws IOException {
        return analyzePurchase(symbol, amount);
    }

    public AnalysisService.Result analyzePurchase(String symbol, double quantity) throws IOException {
        return analyzePurchase(symbol, AssetPosition.decimal(quantity, "Quantité")).comparison();
    }

    public Scenario analyzePurchase(String symbol, BigDecimal amount) throws IOException {
        AssetPosition.positive(amount, "Quantité");
        Portfolio current = portfolio;
        var proposed = quote(symbol);
        var next = current.transact(proposed, amount, true);
        var market = new LinkedHashMap<String,MarketDataApi.Series>();
        market.put(proposed.symbol(), proposed);
        for (var asset : current.assets())
            if (!market.containsKey(asset.symbol())) market.put(asset.symbol(), quote(asset.symbol()));
        var before = analysisService.value(current, market);
        var sample = analysisService.sample(List.copyOf(market.values()));
        var after = analysisService.value(next, market);
        var comparison = new AnalysisService(sample, before, after, 1, null).compareBeforeAfter();
        int index = sample.symbols().indexOf(proposed.symbol());
        double volatility = Math.sqrt(AnalysisService.SESSIONS * sample.covariance()[index][index]);
        var report = report(sample, new View(next, market, after), comparison.riskAfter());
        return new Scenario(comparison, report, next.cash(), volatility, variation(proposed, 1),
                variation(proposed, TREND_SESSIONS));
    }

    private static double variation(MarketDataApi.Series series, int sessions) {
        LocalDate prior = series.date();
        for (int i = 0; i < sessions && prior != null; i++) prior = series.prices().lowerKey(prior);
        if (prior == null) return Double.NaN;
        BigDecimal base = series.prices().get(prior);
        return series.price().subtract(base).divide(base, AssetPosition.PRECISION).doubleValue();
    }

    public Proposal optimize(List<String> symbols, double cap, Double target) throws IOException {
        var series = new ArrayList<MarketDataApi.Series>();
        for (String symbol : symbols) series.add(quote(symbol));
        var sample = analysisService.sample(series);
        return new Proposal(sample, analysisService.optimizeAllocation(sample, cap, target), view(false).valuation().weights());
    }
    @Override public synchronized void close() throws IOException { repository.close(); }
}
