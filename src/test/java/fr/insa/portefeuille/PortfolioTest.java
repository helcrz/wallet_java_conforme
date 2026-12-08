package fr.insa.portefeuille;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PortfolioTest {
    @TempDir Path dir;
    private final Portfolio start = Portfolio.create("Atelier", bd("10000"));
    static BigDecimal bd(String s) { return new BigDecimal(s); }
    static MarketDataApi.Series series(String symbol, String... prices) {
        var data = new TreeMap<LocalDate,BigDecimal>();
        for (int i=0; i<prices.length; i++) data.put(LocalDate.of(2025,1,6).plusDays(i), bd(prices[i]));
        return new MarketDataApi.Series(symbol,symbol,"Action",data);
    }
    static void equalAmount(String expected, BigDecimal actual) { assertEquals(0, bd(expected).compareTo(actual)); }

    @Test void weightedCostAndRealizedGain() {
        var low = series("IBM","100");
        var high = series("IBM","150");
        var p = start.transact(low,bd("2"),true).transact(high,bd("3"),true);
        equalAmount("130",p.assets().getFirst().averageBuyPrice());
        p = p.transact(high,bd("2"),false);
        var view = new AnalysisService().value(p,Map.of("IBM",high));
        equalAmount("60",p.assets().getFirst().profit(high.price()));
        equalAmount("10100",view.total());
        assertEquals(.01,view.performance(),1e-10);
        var sold = p.transact(high,bd("3"),false);
        assertTrue(sold.assets().isEmpty());
        equalAmount("10100",sold.cash());
    }
    @Test void invalidTradesAreRejected() {
        var s = series("IBM","100");
        assertThrows(IllegalArgumentException.class,() -> start.transact(s,bd("101"),true));
        assertThrows(IllegalArgumentException.class,() -> start.transact(s,bd("-1"),true));
        assertThrows(IllegalArgumentException.class,() -> start.transact(s,bd("0"),false));
        assertThrows(IllegalArgumentException.class,() -> start.transact(s,bd("1"),false));
        var p = start.transact(s,bd("0.25"),true);
        assertThrows(IllegalArgumentException.class,() -> p.transact(s,bd(".251"),false));
        equalAmount("9975",p.cash());
    }
    @Test void persistenceAndReadOnlyScenarios() throws Exception {
        Path file = dir.resolve("book.json");
        Portfolio expected;
        try (var service = open(file)) {
            service.trade("ibm",bd("1.5"),true);
            service.profile(Portfolio.Profile.PRUDENT);
            String before = Files.readString(file);
            var preview = service.preview("SPY",bd("1"));
            assertTrue(preview.cashAfter().compareTo(service.portfolio().cash()) < 0);
            assertEquals(preview.before().total(),preview.after().total());
            var proposal = service.optimize(List.of("IBM","SPY"),.75,null);
            assertEquals(1d,proposal.allocation().weights().values().stream().mapToDouble(v->v).sum(),1e-8);
            assertThrows(IllegalArgumentException.class,() -> service.trade("IBM",bd("2"),false));
            assertEquals(before,Files.readString(file));
            assertThrows(java.io.IOException.class,() -> open(file));
            expected = service.portfolio();
        }
        try (var loaded = open(file)) { assertEquals(expected,loaded.portfolio()); }
    }
    @Test void damagedSavePreserved() throws Exception {
        var file = dir.resolve("book.json");
        Files.writeString(file,"{");
        assertThrows(java.io.IOException.class,() -> open(file));
        assertEquals("{",Files.readString(file));
    }
    @Test void presentationScenarioUsesEuroForQuotePreviewAndSavedOrder() throws Exception {
        var initial = Portfolio.create("Présentation", bd("10000"), "EUR");
        var api = MarketDataApi.demonstration();
        var file = dir.resolve("demo-eur.json");
        try (var service = new PortfolioService(file, api, initial)) {
            equalAmount("400", service.quote("MSFT").price());
            assertEquals("EUR", service.quote("MSFT").currency());
            String saved = Files.readString(file);
            var preview = service.analyzePurchase("MSFT", bd("5"));
            equalAmount("8000", preview.cashAfter());
            equalAmount("10000", preview.after().total());
            assertEquals(.20, preview.after().weights().get("MSFT"), 1e-12);
            assertEquals(0, preview.riskBefore().volatility());
            assertTrue(preview.report().risk().volatility() > 0);
            assertTrue(Double.isFinite(preview.recentReturn()));
            assertEquals(saved, Files.readString(file));
            assertTrue(service.portfolio().assets().isEmpty());

            service.buyAsset("MSFT", 5);
            var snapshot = service.portfolio();
            equalAmount("8000", snapshot.cash());
            equalAmount("5", snapshot.findAsset("MSFT").quantity());
            equalAmount("10000", service.view(false).valuation().total());
            snapshot.updateCash(-1000);
            snapshot.findAsset("MSFT").addQuantity(1, 200);
            equalAmount("8000", service.portfolio().cash());
            equalAmount("5", service.portfolio().findAsset("MSFT").quantity());
        }
        try (var restored = new PortfolioService(file, api, initial)) {
            assertEquals("EUR", restored.portfolio().currency());
            equalAmount("8000", restored.portfolio().cash());
            equalAmount("400", restored.portfolio().trades().getFirst().price());
        }
    }

    @Test void manualPricesReproduceReportCasesE1ThroughE4() throws Exception {
        var initial = Portfolio.create("Prototype", bd("10000"), "EUR");
        var file = dir.resolve("prototype.json");
        try (var service = new PortfolioService(file, MarketDataApi.demonstration(), initial)) {
            service.buyAsset("MSFT", 5, 400);
            equalAmount("8000", service.portfolio().cash());
            assertEquals(10000.0, service.portfolio().getTotalValue(Map.of("MSFT", 400.0)));

            service.buyAsset("MSFT", 5, 600);
            equalAmount("5000", service.portfolio().cash());
            equalAmount("500", service.portfolio().findAsset("MSFT").averageBuyPrice());

            service.sellAsset("MSFT", 2, 550);
            var portfolio = service.portfolio();
            var position = portfolio.findAsset("MSFT");
            equalAmount("6100", portfolio.cash());
            equalAmount("8", position.quantity());
            equalAmount("500", position.averageBuyPrice());
            assertEquals(4400.0, position.getCurrentValue(550));
            assertEquals(400.0, position.getProfitLoss(550));

            String saved = Files.readString(file);
            assertThrows(IllegalArgumentException.class, () -> service.buyAsset("MSFT", 20, 550));
            assertThrows(IllegalArgumentException.class, () -> service.sellAsset("MSFT", 9, 550));
            assertEquals(portfolio, service.portfolio());
            assertEquals(saved, Files.readString(file));
        }
    }

    @Test void restoresTheOriginalUsdJsonFormat() throws Exception {
        var file = dir.resolve("original-format.json");
        Files.writeString(file, """
                {
                  "name": "Ancien portefeuille",
                  "currency": "USD",
                  "initialCash": 10000,
                  "cash": 9800,
                  "profile": "PRUDENT",
                  "assets": [{
                    "symbol": "IBM", "name": "IBM", "type": "Action", "currency": "USD",
                    "quantity": 2, "averageBuyPrice": 100
                  }],
                  "trades": [{
                    "date": "2025-01-08", "priceDate": "2025-01-07", "symbol": "IBM",
                    "purchase": true, "quantity": 2, "price": 100
                  }]
                }
                """);
        try (var service = open(file)) {
            var portfolio = service.portfolio();
            assertEquals(Portfolio.Profile.PRUDENT, portfolio.profile());
            equalAmount("9800", portfolio.cash());
            assertEquals("IBM", portfolio.findAsset("IBM").getSymbol());
            assertEquals(10000.0, portfolio.getTotalValue(Map.of("IBM", 100.0)));
        }
    }

    private PortfolioService open(Path path) throws Exception {
        return new PortfolioService(path,new MarketDataApi(""),start);
    }
}
