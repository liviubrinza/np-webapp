package com.brinza.notary.service;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.ActTypeExtraFee;
import com.brinza.notary.domain.FeeGrid;
import com.brinza.notary.domain.FeeGridBracket;
import com.brinza.notary.domain.FixedFeeAct;
import com.brinza.notary.domain.SystemSetting;
import com.brinza.notary.domain.VatRate;
import com.brinza.notary.dto.ActTypeForm;
import com.brinza.notary.dto.FeeGridForm;
import com.brinza.notary.dto.FeeTaxSettingsForm;
import com.brinza.notary.dto.FixedFeeActsForm;
import com.brinza.notary.dto.VatRatesForm;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.FixedFeeActRepository;
import com.brinza.notary.repository.SystemSettingRepository;
import com.brinza.notary.repository.VatRateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/**
 * Configurare &gt; Onorarii (values for the Utilitare &gt; Onorarii calculator): act types with their dated grids and extra fees,
 * fixed-fee acts, the VAT history and the transfer-tax/OCPI rates. Everything the calculator uses
 * is edited here rather than hard-coded, since the official grids and rates change. Validation
 * failures are {@link IllegalArgumentException}s carrying a user-facing (Romanian) message.
 */
@Service
public class FeeConfigurationService {

    private static final Logger log = LoggerFactory.getLogger(FeeConfigurationService.class);

    public static final String KEY_TRANSFER_TAX_SHORT_PERCENT = "fees.transfer-tax-short-percent";
    public static final String KEY_TRANSFER_TAX_LONG_PERCENT = "fees.transfer-tax-long-percent";
    public static final String KEY_HOLDING_YEARS_THRESHOLD = "fees.holding-years-threshold";
    public static final String KEY_OCPI_INDIVIDUAL_PERCENT = "fees.ocpi-individual-percent";
    public static final String KEY_OCPI_LEGAL_ENTITY_PERCENT = "fees.ocpi-legal-entity-percent";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ActTypeRepository actTypeRepository;
    private final FixedFeeActRepository fixedFeeActRepository;
    private final VatRateRepository vatRateRepository;
    private final SystemSettingRepository systemSettingRepository;

    public FeeConfigurationService(ActTypeRepository actTypeRepository, FixedFeeActRepository fixedFeeActRepository,
                                   VatRateRepository vatRateRepository, SystemSettingRepository systemSettingRepository) {
        this.actTypeRepository = actTypeRepository;
        this.fixedFeeActRepository = fixedFeeActRepository;
        this.vatRateRepository = vatRateRepository;
        this.systemSettingRepository = systemSettingRepository;
    }

    // ---- act types ----

    @Transactional(readOnly = true)
    public List<ActType> listActTypes() {
        return actTypeRepository.findAllByOrderByNameAsc();
    }

    /** Creates an act type with neutral defaults (coefficient 100% on the fee only, no tax, no OCPI). */
    @Transactional
    public Long createActType(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Numele tipului de act este obligatoriu.");
        }
        if (actTypeRepository.findByName(trimmed).isPresent()) {
            throw new IllegalArgumentException("Există deja un tip de act cu acest nume.");
        }
        Long id = actTypeRepository.save(new ActType(trimmed)).getId();
        log.info("Act type created: id={}", id);
        return id;
    }

    @Transactional(readOnly = true)
    public ActTypeForm getActTypeForm(Long id) {
        ActType actType = findActType(id);
        ActTypeForm form = new ActTypeForm();
        form.setName(actType.getName());
        form.setCoefficientPercent(plain(actType.getCoefficientPercent()));
        form.setCoefficientOnFee(actType.isCoefficientOnFee());
        form.setCoefficientOnTax(actType.isCoefficientOnTax());
        form.setCoefficientOnOcpi(actType.isCoefficientOnOcpi());
        form.setTransferTaxApplicable(actType.isTransferTaxApplicable());
        form.setKinshipExemptionAllowed(actType.isKinshipExemptionAllowed());
        form.setOcpiApplicable(actType.isOcpiApplicable());
        form.setLegalReductionPercent(plain(actType.getLegalReductionPercent()));
        form.setArchivingFee(plain(actType.getArchivingFee()));
        form.setExtraFees(actType.getExtraFees().stream()
                .map(fee -> new ActTypeForm.ExtraFeeRow(fee.getName(), plain(fee.getAmount()), fee.getPayer()))
                .toList());
        return form;
    }

    @Transactional
    public void updateActType(Long id, ActTypeForm form) {
        ActType actType = findActType(id);
        String name = form.getName() == null ? "" : form.getName().trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Numele tipului de act este obligatoriu.");
        }
        actTypeRepository.findByName(name)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new IllegalArgumentException("Există deja un tip de act cu acest nume.");
                });
        requirePercent(form.getCoefficientPercent(), "Coeficientul");
        requirePercent(form.getLegalReductionPercent(), "Reducerea legală");
        requireNonNegative(form.getArchivingFee(), "Tariful de arhivare");
        List<ActTypeExtraFee> extraFees = new ArrayList<>();
        for (ActTypeForm.ExtraFeeRow row : form.getExtraFees()) {
            if (row == null || row.isBlank()) {
                continue;
            }
            if (row.getName() == null || row.getName().isBlank() || row.getPayer() == null) {
                throw new IllegalArgumentException("Fiecare taxă suplimentară trebuie să aibă nume, sumă și plătitor.");
            }
            requireNonNegative(row.getAmount(), "Suma fiecărei taxe suplimentare");
            extraFees.add(new ActTypeExtraFee(row.getName().trim(), row.getAmount(), row.getPayer()));
        }
        actType.setName(name);
        actType.setCoefficientPercent(form.getCoefficientPercent());
        actType.setCoefficientOnFee(form.isCoefficientOnFee());
        actType.setCoefficientOnTax(form.isCoefficientOnTax());
        actType.setCoefficientOnOcpi(form.isCoefficientOnOcpi());
        actType.setTransferTaxApplicable(form.isTransferTaxApplicable());
        actType.setKinshipExemptionAllowed(form.isKinshipExemptionAllowed());
        actType.setOcpiApplicable(form.isOcpiApplicable());
        actType.setLegalReductionPercent(form.getLegalReductionPercent());
        actType.setArchivingFee(form.getArchivingFee());
        actType.replaceExtraFees(extraFees);
        log.info("Act type updated: id={}", id);
    }

    @Transactional
    public void deleteActType(Long id) {
        actTypeRepository.delete(findActType(id));
        log.info("Act type deleted: id={}", id);
    }

    // ---- grids ----

    @Transactional(readOnly = true)
    public List<FeeGridForm> getGridForms(Long actTypeId) {
        return findActType(actTypeId).getGrids().stream().map(FeeConfigurationService::toForm).toList();
    }

    /** Adds a grid starting on {@code effectiveFrom}, pre-filled from the act type's latest grid. */
    @Transactional
    public void createGrid(Long actTypeId, LocalDate effectiveFrom) {
        ActType actType = findActType(actTypeId);
        if (effectiveFrom == null) {
            throw new IllegalArgumentException("Data intrării în vigoare este obligatorie.");
        }
        requireUniqueEffectiveDate(actType, effectiveFrom, null);
        FeeGrid latest = actType.getGrids().stream().max(Comparator.comparing(FeeGrid::getEffectiveFrom)).orElse(null);
        FeeGrid grid;
        if (latest == null) {
            grid = new FeeGrid(effectiveFrom, BigDecimal.ZERO);
            grid.replaceBrackets(List.of(new FeeGridBracket(BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.ZERO)));
        } else {
            grid = new FeeGrid(effectiveFrom, latest.getMinimumFee());
            grid.replaceBrackets(latest.getBrackets().stream()
                    .map(b -> new FeeGridBracket(b.getLowerBound(), b.getUpperBound(), b.getFixedAmount(), b.getPercentage()))
                    .toList());
        }
        actType.addGrid(grid);
        log.info("Fee grid created: actTypeId={}, effectiveFrom={}", actTypeId, effectiveFrom);
    }

    /**
     * Replaces a grid's date, minimum and brackets.
     *
     * @return non-blocking warnings: brackets whose fixed amount differs from the fee computed at
     *         the end of the previous bracket (the grid is saved anyway)
     */
    @Transactional
    public List<String> updateGrid(Long actTypeId, Long gridId, FeeGridForm form) {
        ActType actType = findActType(actTypeId);
        FeeGrid grid = findGrid(actType, gridId);
        if (form.getEffectiveFrom() == null) {
            throw new IllegalArgumentException("Data intrării în vigoare este obligatorie.");
        }
        requireUniqueEffectiveDate(actType, form.getEffectiveFrom(), gridId);
        requireNonNegative(form.getMinimumFee(), "Onorariul minim");
        List<FeeGridForm.BracketRow> rows = form.getBrackets().stream()
                .filter(row -> row != null && !row.isBlank())
                .sorted(Comparator.comparing(FeeGridForm.BracketRow::getLowerBound,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        List<String> warnings = validateBrackets(rows);
        grid.setEffectiveFrom(form.getEffectiveFrom());
        grid.setMinimumFee(form.getMinimumFee());
        grid.replaceBrackets(rows.stream()
                .map(row -> new FeeGridBracket(row.getLowerBound(), row.getUpperBound(), row.getFixedAmount(), row.getPercentage()))
                .toList());
        log.info("Fee grid updated: actTypeId={}, gridId={}, brackets={}", actTypeId, gridId, rows.size());
        return warnings;
    }

    @Transactional
    public void deleteGrid(Long actTypeId, Long gridId) {
        ActType actType = findActType(actTypeId);
        actType.removeGrid(findGrid(actType, gridId));
        log.info("Fee grid deleted: actTypeId={}, gridId={}", actTypeId, gridId);
    }

    /**
     * Brackets (sorted by lower bound) must start at 0, follow each other with no gap or overlap
     * (each lower bound equals the previous upper bound) and end with an open upper bound.
     *
     * @return warnings for fixed amounts that don't match the end of the previous bracket
     */
    static List<String> validateBrackets(List<FeeGridForm.BracketRow> rows) {
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Grila trebuie să aibă cel puțin o tranșă.");
        }
        for (FeeGridForm.BracketRow row : rows) {
            requireNonNegative(row.getLowerBound(), "Pragul de jos al fiecărei tranșe");
            requireNonNegative(row.getFixedAmount(), "Suma fixă a fiecărei tranșe");
            requirePercent(row.getPercentage(), "Procentul fiecărei tranșe");
            if (row.getUpperBound() != null && row.getUpperBound().compareTo(row.getLowerBound()) <= 0) {
                throw new IllegalArgumentException("Tranșa de la " + formatLei(row.getLowerBound())
                        + " are pragul de sus mai mic sau egal cu pragul de jos.");
            }
        }
        if (rows.getFirst().getLowerBound().signum() != 0) {
            throw new IllegalArgumentException("Prima tranșă trebuie să înceapă de la 0 lei.");
        }
        List<String> warnings = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            FeeGridForm.BracketRow previous = rows.get(i - 1);
            FeeGridForm.BracketRow current = rows.get(i);
            if (previous.getUpperBound() == null) {
                throw new IllegalArgumentException("Doar ultima tranșă poate avea pragul de sus necompletat.");
            }
            int comparison = current.getLowerBound().compareTo(previous.getUpperBound());
            if (comparison > 0) {
                throw new IllegalArgumentException("Grila nu este continuă: lipsesc valorile dintre "
                        + formatLei(previous.getUpperBound()) + " și " + formatLei(current.getLowerBound()) + ".");
            }
            if (comparison < 0) {
                throw new IllegalArgumentException("Tranșele se suprapun: tranșa de la " + formatLei(current.getLowerBound())
                        + " începe înainte de sfârșitul celei anterioare (" + formatLei(previous.getUpperBound()) + ").");
            }
            BigDecimal expected = previous.getFixedAmount()
                    .add(percentOf(previous.getUpperBound().subtract(previous.getLowerBound()), previous.getPercentage()))
                    .setScale(2, RoundingMode.HALF_UP);
            if (expected.compareTo(current.getFixedAmount()) != 0) {
                warnings.add("Tranșa de la " + formatLei(current.getLowerBound()) + ": suma fixă "
                        + formatLei(current.getFixedAmount()) + " diferă de onorariul calculat la capătul tranșei anterioare ("
                        + formatLei(expected) + ").");
            }
        }
        if (rows.getLast().getUpperBound() != null) {
            throw new IllegalArgumentException("Ultima tranșă trebuie să aibă pragul de sus necompletat (fără limită).");
        }
        return warnings;
    }

    // ---- fixed-fee acts ----

    @Transactional(readOnly = true)
    public FixedFeeActsForm getFixedFeeActs() {
        FixedFeeActsForm form = new FixedFeeActsForm();
        form.setActs(fixedFeeActRepository.findAllByOrderByNameAsc().stream()
                .map(act -> new FixedFeeActsForm.Row(act.getName(), plain(act.getAmount())))
                .toList());
        return form;
    }

    @Transactional
    public void saveFixedFeeActs(FixedFeeActsForm form) {
        List<FixedFeeAct> acts = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (FixedFeeActsForm.Row row : form.getActs()) {
            if (row == null || row.isBlank()) {
                continue;
            }
            if (row.getName() == null || row.getName().isBlank()) {
                throw new IllegalArgumentException("Fiecare act cu onorariu fix trebuie să aibă un nume.");
            }
            requireNonNegative(row.getAmount(), "Onorariul fiecărui act");
            if (!names.add(row.getName().trim())) {
                throw new IllegalArgumentException("Actul „" + row.getName().trim() + "” apare de două ori.");
            }
            acts.add(new FixedFeeAct(row.getName().trim(), row.getAmount()));
        }
        fixedFeeActRepository.deleteAllInBatch();
        fixedFeeActRepository.saveAll(acts);
        log.info("Fixed-fee acts saved: {}", acts.size());
    }

    // ---- VAT ----

    @Transactional(readOnly = true)
    public VatRatesForm getVatRates() {
        VatRatesForm form = new VatRatesForm();
        form.setRates(vatRateRepository.findAllByOrderByEffectiveFromAsc().stream()
                .map(rate -> new VatRatesForm.Row(rate.getEffectiveFrom(), plain(rate.getRatePercent())))
                .toList());
        return form;
    }

    @Transactional
    public void saveVatRates(VatRatesForm form) {
        List<VatRate> rates = new ArrayList<>();
        Set<LocalDate> dates = new HashSet<>();
        for (VatRatesForm.Row row : form.getRates()) {
            if (row == null || row.isBlank()) {
                continue;
            }
            if (row.getEffectiveFrom() == null) {
                throw new IllegalArgumentException("Fiecare cotă de TVA trebuie să aibă o dată de intrare în vigoare.");
            }
            requirePercent(row.getRatePercent(), "Cota de TVA");
            if (!dates.add(row.getEffectiveFrom())) {
                throw new IllegalArgumentException("Două cote de TVA nu pot intra în vigoare la aceeași dată.");
            }
            rates.add(new VatRate(row.getEffectiveFrom(), row.getRatePercent()));
        }
        if (rates.isEmpty()) {
            throw new IllegalArgumentException("Trebuie configurată cel puțin o cotă de TVA.");
        }
        vatRateRepository.deleteAllInBatch();
        vatRateRepository.saveAll(rates);
        log.info("VAT rates saved: {}", rates.size());
    }

    // ---- transfer tax & OCPI ----

    @Transactional(readOnly = true)
    public FeeTaxSettingsForm getTaxSettings() {
        FeeTaxSettingsForm form = new FeeTaxSettingsForm();
        form.setTransferTaxShortPercent(plain(decimalSetting(KEY_TRANSFER_TAX_SHORT_PERCENT)));
        form.setTransferTaxLongPercent(plain(decimalSetting(KEY_TRANSFER_TAX_LONG_PERCENT)));
        form.setHoldingYearsThreshold(Integer.parseInt(setting(KEY_HOLDING_YEARS_THRESHOLD)));
        form.setOcpiIndividualPercent(plain(decimalSetting(KEY_OCPI_INDIVIDUAL_PERCENT)));
        form.setOcpiLegalEntityPercent(plain(decimalSetting(KEY_OCPI_LEGAL_ENTITY_PERCENT)));
        return form;
    }

    @Transactional
    public void saveTaxSettings(FeeTaxSettingsForm form) {
        requirePercent(form.getTransferTaxShortPercent(), "Impozitul pe transfer (deținere până la prag)");
        requirePercent(form.getTransferTaxLongPercent(), "Impozitul pe transfer (deținere peste prag)");
        requirePercent(form.getOcpiIndividualPercent(), "Tariful OCPI pentru persoane fizice");
        requirePercent(form.getOcpiLegalEntityPercent(), "Tariful OCPI pentru persoane juridice");
        if (form.getHoldingYearsThreshold() == null || form.getHoldingYearsThreshold() < 0) {
            throw new IllegalArgumentException("Pragul de ani de deținere trebuie să fie un număr pozitiv.");
        }
        saveSetting(KEY_TRANSFER_TAX_SHORT_PERCENT, form.getTransferTaxShortPercent().toPlainString());
        saveSetting(KEY_TRANSFER_TAX_LONG_PERCENT, form.getTransferTaxLongPercent().toPlainString());
        saveSetting(KEY_HOLDING_YEARS_THRESHOLD, form.getHoldingYearsThreshold().toString());
        saveSetting(KEY_OCPI_INDIVIDUAL_PERCENT, form.getOcpiIndividualPercent().toPlainString());
        saveSetting(KEY_OCPI_LEGAL_ENTITY_PERCENT, form.getOcpiLegalEntityPercent().toPlainString());
        log.info("Transfer tax / OCPI settings saved");
    }

    // ---- helpers ----

    private ActType findActType(Long id) {
        return actTypeRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Act type " + id + " not found"));
    }

    private static FeeGrid findGrid(ActType actType, Long gridId) {
        return actType.getGrids().stream()
                .filter(grid -> Objects.equals(grid.getId(), gridId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Fee grid " + gridId + " not found"));
    }

    private static void requireUniqueEffectiveDate(ActType actType, LocalDate date, Long exceptGridId) {
        boolean taken = actType.getGrids().stream()
                .anyMatch(grid -> grid.getEffectiveFrom().equals(date)
                        && (exceptGridId == null || !exceptGridId.equals(grid.getId())));
        if (taken) {
            throw new IllegalArgumentException("Există deja o grilă care intră în vigoare la această dată.");
        }
    }

    private static FeeGridForm toForm(FeeGrid grid) {
        FeeGridForm form = new FeeGridForm();
        form.setId(grid.getId());
        form.setEffectiveFrom(grid.getEffectiveFrom());
        form.setMinimumFee(plain(grid.getMinimumFee()));
        form.setBrackets(grid.getBrackets().stream()
                .map(b -> new FeeGridForm.BracketRow(plain(b.getLowerBound()), plain(b.getUpperBound()),
                        plain(b.getFixedAmount()), plain(b.getPercentage())))
                .toList());
        return form;
    }

    private static BigDecimal plain(BigDecimal value) {
        return value == null ? null : new BigDecimal(value.stripTrailingZeros().toPlainString());
    }

    static void requireNonNegative(BigDecimal value, String label) {
        if (value == null || value.signum() < 0) {
            throw new IllegalArgumentException(label + " trebuie completat și să nu fie negativ.");
        }
    }

    static void requirePercent(BigDecimal value, String label) {
        if (value == null || value.signum() < 0 || value.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException(label + " trebuie să fie un procent între 0 și 100.");
        }
    }

    static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return amount.multiply(percent).divide(HUNDRED);
    }

    /** App-wide money format for messages: 1,234.50 lei (see {@code GroupedNumberBindingAdvice}). */
    static String formatLei(BigDecimal amount) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(amount) + " lei";
    }

    BigDecimal decimalSetting(String key) {
        return new BigDecimal(setting(key));
    }

    String setting(String key) {
        return systemSettingRepository.findBySettingKey(key)
                .map(SystemSetting::getSettingValue)
                .orElseThrow(() -> new IllegalStateException("Missing fee setting " + key));
    }

    private void saveSetting(String key, String value) {
        SystemSetting setting = systemSettingRepository.findBySettingKey(key).orElseGet(() -> new SystemSetting(key));
        setting.setSettingValue(value);
        systemSettingRepository.save(setting);
    }
}
