package de.hf.myfinance.securitymetrics;

import de.hf.myfinance.restmodel.InstrumentType;
import de.hf.myfinance.restmodel.SecurityMetrics;
import de.hf.myfinance.securitymetrics.persistence.repositories.InstrumentRepository;
import de.hf.myfinance.securitymetrics.persistence.repositories.PriceRepository;
import de.hf.myfinance.securitymetrics.service.SecurityMetricsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.hf.myfinance.restmodel.AdditionalProperties;
import de.hf.myfinance.restmodel.EndOfDayPrice;
import de.hf.myfinance.restmodel.Instrument;
import de.hf.myfinance.securitymetrics.persistence.DataReader;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.MockBean;
import reactor.core.publisher.Mono;

@SpringBootTest(webEnvironment = RANDOM_PORT)
@Testcontainers
@Import({TestChannelBinderConfiguration.class})
public class SecurityMetricsServiceTest extends EventProcessorTestBase{

    @Autowired
    SecurityMetricsService securityMetricsService;
    @Autowired
    InstrumentRepository instrumentRepository;
    @Autowired
    PriceRepository priceRepository;

    @MockBean
    private DataReader reader;

    @Test
    void convertCurrencyToEur() {

        var eur = new Instrument();
        eur.setBusinesskey("EUR");
        eur.setDescription("Euro");
        eur.setInstrumentType(InstrumentType.CURRENCY);
        


        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.empty());
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USDkey")));
        Mockito.when(reader.findPriceByBusinesskey("USDkey")).thenReturn(Mono.just(new EndOfDayPrice(0.5, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(eur));


        var result = securityMetricsService.validateSecurityMetrics(securityMetrics).block();
        assertEquals(50, result.getPrice());
        final List<String> messages = getMessages("securityMetricsApproved-out-0");
        assertEquals(1, messages.size());
    }

    @Test
    void testConvertCurrency_EURToUSD_returnsConvertedValue() {
        String fromCurrency = "EUR";
        String toCurrency = "USD";
        String businesskey = "test";
        double value = 100.0;

        Instrument instrument = new Instrument();
        instrument.setBusinesskey(businesskey);
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test instrument");

        SecurityMetrics securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey(businesskey);
        securityMetrics.setCurrencyKey(toCurrency);
        securityMetrics.setFiscalEndDate(LocalDate.now());

        EndOfDayPrice price = new EndOfDayPrice(value, fromCurrency);
        EndOfDayPrice toCurrencyPrice = new EndOfDayPrice(0.85, toCurrency);

        var usd = new Instrument();
        usd.setBusinesskey("USD");
        usd.setDescription("US Dollar");
        usd.setInstrumentType(InstrumentType.CURRENCY);

        Mockito.when(reader.findInstrumentByBusinesskey(businesskey)).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey(businesskey)).thenReturn(Mono.empty());
        Mockito.when(reader.findPriceByBusinesskey(businesskey)).thenReturn(Mono.just(price));
        Mockito.when(reader.findPriceByBusinesskey(toCurrency)).thenReturn(Mono.just(toCurrencyPrice));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(usd));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(securityMetrics).block();

        assertEquals(value / 0.85, result.getPrice());
    }

    @Test
    void testRecalcSecurityMetrics_avgFcf() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        fcf.put(2020, 100.0);
        fcf.put(2021, 110.0);
        fcf.put(2022, 120.0);
        fcf.put(2023, 130.0);
        fcf.put(2024, 140.0);
        fcf.put(2019, 90.0);
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(120.0, result.getAvgFreeCashflow5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcf_lessThan5() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        fcf.put(2022, 120.0);
        fcf.put(2023, 130.0);
        fcf.put(2024, 140.0);
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(130.0, result.getAvgFreeCashflow5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcf_empty() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(0.0, result.getAvgFreeCashflow5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcfGrowth() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        fcf.put(2020, 100.0);
        fcf.put(2021, 110.0);
        fcf.put(2022, 120.0);
        fcf.put(2023, 130.0);
        fcf.put(2024, 140.0);
        fcf.put(2019, 90.0);
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(0.0924, result.getAvgFreeCashflowGrowth5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcfGrowth_lessThan5() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        fcf.put(2022, 120.0);
        fcf.put(2023, 130.0);
        fcf.put(2024, 140.0);
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(0.08, result.getAvgFreeCashflowGrowth5Y(), 0.01);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcfGrowth_empty() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(0.0, result.getAvgFreeCashflowGrowth5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_avgFcfGrowth_withZero() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        Map<Integer, Double> fcf = new HashMap<>();
        fcf.put(2022, 120.0);
        fcf.put(2023, 0.0);
        fcf.put(2024, 140.0);
        securityMetrics.setHistoricalFreeCashflow(fcf);

        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(-1.0, result.getAvgFreeCashflowGrowth5Y(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_intrinsicValue_withoutExpectedFcf() {
        var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        securityMetrics.setSharesOutstanding(1000.0);
        securityMetrics.setAvgMarktcapFreeCashflowRatio(10.0);
        securityMetrics.setOperatingCashflow(1000.0 );
        securityMetrics.setCapitalExpenditures(0.0);
        
        Map<Integer, Double> expectedFcf = new HashMap<>();
        for(int i=0; i<10; i++) {
            expectedFcf.put(i+1, 1000.0 *Math.pow(1.1, i));
        }
        securityMetrics.setExpectedFreeCashflow(1000.0);
        securityMetrics.setExpectedCashflowGrowth(1.1);


        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(20, result.getIntrinsicValue(), 0.001);
    }

    @Test
    void testRecalcSecurityMetrics_intrinsicValue_withExpectedFcf() {
                var securityMetrics = new SecurityMetrics();
        securityMetrics.setBusinesskey("test");
        securityMetrics.setCurrencyKey("EUR");
        securityMetrics.setFiscalEndDate(LocalDate.now());
        securityMetrics.setSharesOutstanding(1000.0);
        securityMetrics.setAvgMarktcapFreeCashflowRatio(10.0);
        securityMetrics.setOperatingCashflow(1000.0 );
        securityMetrics.setCapitalExpenditures(0.0);
        securityMetrics.setExpectedFreeCashflow(1000.0);
        securityMetrics.setExpectedCashflowGrowth(1.1);
        
        Map<Integer, Double> expectedFcf = new HashMap<>();
        for(int i=0; i<10; i++) {
            expectedFcf.put(i+1, 1.1);
        }
        securityMetrics.setExpectedFreeCashflowGrowthPerYear(expectedFcf);
        securityMetrics.setExpectedFreeCashflow(1000.0);
        securityMetrics.setExpectedCashflowGrowth(1.1);


        Instrument instrument = new Instrument();
        instrument.setBusinesskey("test");
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("test");
        Mockito.when(reader.findInstrumentByBusinesskey("test")).thenReturn(Mono.just(instrument));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("test")).thenReturn(Mono.just(securityMetrics));
        Mockito.when(reader.findPriceByBusinesskey("test")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "EUR")));
        Mockito.when(reader.findInstrumentByBusinesskey("EUR")).thenReturn(Mono.just(new Instrument()));


        var result = securityMetricsService.recalcSecurityMetrics("test").block();
        assertEquals(20, result.getIntrinsicValue(), 0.001);
    }

    private Instrument equity(String businesskey) {
        Instrument instrument = new Instrument();
        instrument.setBusinesskey(businesskey);
        instrument.setInstrumentType(InstrumentType.EQUITY);
        instrument.setDescription("Test Equity");
        return instrument;
    }

    private Instrument currency(String businesskey, String code) {
        Instrument c = new Instrument();
        c.setBusinesskey(businesskey);
        c.setInstrumentType(InstrumentType.CURRENCY);
        c.setDescription(code);
        c.setAdditionalProperties(Map.of(AdditionalProperties.CURRENCYCODE, code));
        return c;
    }

    @Test
    void validateImportedSecurityMetrics_equalFiscalEndDate_isSkipped() {
        LocalDate reportDate = LocalDate.of(2025, 6, 30);
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("USD");
        existing.setFiscalEndDate(reportDate);
        existing.setRevenue(1000.0);

        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(reportDate);
        imported.setRevenue(1200.0);

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNull(result);
        assertEquals(0, getMessages("securityMetricsApproved-out-0").size());
    }

    @Test
    void validateImportedSecurityMetrics_olderFiscalEndDate_isSkipped() {
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("USD");
        existing.setFiscalEndDate(LocalDate.of(2025, 6, 30));

        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2024, 12, 31));

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNull(result);
        assertEquals(0, getMessages("securityMetricsApproved-out-0").size());
    }

    @Test
    void validateImportedSecurityMetrics_newerDateSameCurrency_resetsFinancialsAndPreservesStaticFields() {
        LocalDateTime manualReviewTs = LocalDateTime.of(2025, 1, 15, 10, 0);
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("USD");
        existing.setFiscalEndDate(LocalDate.of(2024, 12, 31));
        existing.setRevenue(1000.0);
        existing.setTotalAssets(5000.0); // old period financial -> cleared on newer report
        existing.setComment("manual note"); // static config -> preserved
        existing.setLastManualReviewTs(manualReviewTs); // must not be cleared by import
        existing.setHistoricalFreeCashflow(new HashMap<>(Map.of(2019, 50.0, 2024, 90.0)));

        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        imported.setRevenue(1200.0);
        imported.setHistoricalFreeCashflow(new HashMap<>(Map.of(2024, 95.0, 2025, 110.0)));

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNotNull(result);
        assertEquals(LocalDate.of(2025, 6, 30), result.getFiscalEndDate());
        assertEquals("USD", result.getCurrencyKey());
        assertEquals(1200.0, result.getRevenue());
        assertNull(result.getTotalAssets());
        assertEquals("manual note", result.getComment());
        assertEquals(manualReviewTs, result.getLastManualReviewTs());
        // Historical map merged: 2019 kept, 2024 updated, 2025 added
        assertEquals(Map.of(2019, 50.0, 2024, 95.0, 2025, 110.0), result.getHistoricalFreeCashflow());
        assertEquals(1, getMessages("securityMetricsApproved-out-0").size());
    }

    @Test
    void validateImportedSecurityMetrics_newerDateDifferentCurrency_resetsFinancialsAndPreservesStaticFields() {
        LocalDateTime manualReviewTs = LocalDateTime.of(2025, 1, 15, 10, 0);
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("EUR");
        existing.setFiscalEndDate(LocalDate.of(2024, 12, 31));
        existing.setRevenue(1000.0);
        existing.setTotalAssets(5000.0); // old period financial -> cleared
        existing.setComment("old note"); // static config -> preserved
        existing.setAvgMarktcapFreeCashflowRatio(15.0); // static config -> preserved
        existing.setLastManualReviewTs(manualReviewTs);
        existing.setHistoricalFreeCashflow(new HashMap<>(Map.of(2019, 50.0))); // old currency -> must be discarded

        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        imported.setRevenue(1300.0);
        imported.setHistoricalFreeCashflow(new HashMap<>(Map.of(2025, 120.0)));

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNotNull(result);
        assertEquals(LocalDate.of(2025, 6, 30), result.getFiscalEndDate());
        assertEquals("USD", result.getCurrencyKey());
        assertEquals("USD", result.getCurrencyCode());
        assertEquals(1300.0, result.getRevenue());
        assertNull(result.getTotalAssets());
        assertEquals("old note", result.getComment());
        assertEquals(15.0, result.getAvgMarktcapFreeCashflowRatio());
        assertEquals(manualReviewTs, result.getLastManualReviewTs());
        // Old EUR year 2019 discarded, only new USD year 2025 present
        assertEquals(Map.of(2025, 120.0), result.getHistoricalFreeCashflow());
        assertEquals(1, getMessages("securityMetricsApproved-out-0").size());
    }

    @Test
    void validateSecurityMetrics_manualSave_replacesHistoricalMapsToAllowDeletingYears() {
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("USD");
        existing.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        existing.setHistoricalFreeCashflow(new HashMap<>(Map.of(2019, 50.0, 2024, 90.0)));
        existing.setHistoricalRevenue(new HashMap<>(Map.of(2019, 500.0, 2024, 900.0)));

        var manualUpdate = new SecurityMetrics();
        manualUpdate.setBusinesskey("eq1");
        manualUpdate.setCurrencyKey("USD");
        manualUpdate.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        // User deleted 2019 from both maps in the UI
        manualUpdate.setHistoricalFreeCashflow(new HashMap<>(Map.of(2024, 90.0)));
        manualUpdate.setHistoricalRevenue(new HashMap<>());

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(manualUpdate).block();

        assertNotNull(result);
        assertEquals(Map.of(2024, 90.0), result.getHistoricalFreeCashflow());
        assertEquals(Map.of(), result.getHistoricalRevenue());
    }

    @Test
    void validateImportedSecurityMetrics_noExistingRecord_createsFresh() {
        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        imported.setRevenue(1500.0);

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.empty());
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNotNull(result);
        assertEquals(LocalDate.of(2025, 6, 30), result.getFiscalEndDate());
        assertEquals("USD", result.getCurrencyKey());
        assertEquals(1500.0, result.getRevenue());
        assertEquals(1, getMessages("securityMetricsApproved-out-0").size());
    }

    @Test
    void validateImportedSecurityMetrics_withNetIncomeAndShares_calculatesEpsAndDownstreamRatios() {
        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        imported.setNetIncome(1000.0);
        imported.setSharesOutstanding(200.0);
        imported.setTotalAssets(5000.0);
        imported.setTotalEquity(2500.0);

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.empty());
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNotNull(result);
        assertEquals(1000.0, result.getNetIncome(), 0.001);
        assertEquals(5.0, result.getEps(), 0.001);
        assertEquals(20.0, result.getPe(), 0.001);
        assertEquals(20.0, result.getRoa(), 0.001);
        assertEquals(40.0, result.getRoe(), 0.001);
    }

    @Test
    void validateSecurityMetrics_manualEpsUpdate_recalculatesNetIncome() {
        var existing = new SecurityMetrics();
        existing.setBusinesskey("eq1");
        existing.setCurrencyKey("USD");
        existing.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        existing.setNetIncome(1000.0);
        existing.setSharesOutstanding(200.0);
        existing.setEps(5.0);

        var manualUpdate = new SecurityMetrics();
        manualUpdate.setBusinesskey("eq1");
        manualUpdate.setCurrencyKey("USD");
        manualUpdate.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        manualUpdate.setEps(6.0);

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.just(existing));
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(120.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(manualUpdate).block();

        assertNotNull(result);
        assertEquals(6.0, result.getEps(), 0.001);
        assertEquals(1200.0, result.getNetIncome(), 0.001);
        assertEquals(20.0, result.getPe(), 0.001);
    }

    @Test
    void validateImportedSecurityMetrics_zeroSharesOutstanding_doesNotDivideByZero() {
        var imported = new SecurityMetrics();
        imported.setBusinesskey("eq1");
        imported.setCurrencyKey("USD");
        imported.setFiscalEndDate(LocalDate.of(2025, 6, 30));
        imported.setNetIncome(1000.0);
        imported.setSharesOutstanding(0.0);

        Mockito.when(reader.findInstrumentByBusinesskey("eq1")).thenReturn(Mono.just(equity("eq1")));
        Mockito.when(reader.findSecurityMetricsByBusinesskey("eq1")).thenReturn(Mono.empty());
        Mockito.when(reader.findPriceByBusinesskey("eq1")).thenReturn(Mono.just(new EndOfDayPrice(100.0, "USD")));
        Mockito.when(reader.findInstrumentByBusinesskey("USD")).thenReturn(Mono.just(currency("USD", "USD")));

        SecurityMetrics result = securityMetricsService.validateSecurityMetrics(imported, true).block();

        assertNotNull(result);
        assertEquals(1000.0, result.getNetIncome(), 0.001);
        assertNull(result.getEps());
        assertNull(result.getPe());
    }
}