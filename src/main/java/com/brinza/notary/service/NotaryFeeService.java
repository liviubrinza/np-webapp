package com.brinza.notary.service;

import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.FeeGrid;
import com.brinza.notary.domain.FeeGridBracket;
import com.brinza.notary.domain.FeePayer;
import com.brinza.notary.domain.FixedFeeAct;
import com.brinza.notary.domain.VatRate;
import com.brinza.notary.dto.FeeCalculationRequest;
import com.brinza.notary.dto.FeeCalculationResult;
import com.brinza.notary.dto.FeeCalculationResult.AppliedBracket;
import com.brinza.notary.dto.FeeCalculationResult.FeeLine;
import com.brinza.notary.dto.FeeCalculationResult.TaxLine;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.FixedFeeActRepository;
import com.brinza.notary.repository.VatRateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.brinza.notary.service.FeeConfigurationService.percentOf;

/**
 * The Onorarii calculator. Grid-priced acts: base = max(declared price, expertise value), times the
 * act type's coefficient where it applies; fee from the grid valid on the act date (fixed amount +
 * percent of what exceeds the bracket's lower bound), never below the grid's minimum; optional
 * legal reduction, then optional markup; plus the act type's archiving tariff; VAT on fee +
 * archiving tariff at the rate valid on the act date;
 * OCPI fee for the buyer; transfer tax for the seller, per acquired share. Fixed-fee acts: fixed
 * amount, optional markup, VAT.
 *
 * <p>All arithmetic is {@link BigDecimal}; every displayed amount is rounded half-up to 2
 * decimals, and totals are sums of the displayed amounts. Invalid input raises
 * {@link IllegalArgumentException} with a user-facing message.
 */
@Service
public class NotaryFeeService {

    public static final String GRID_ACT_PREFIX = "act-";
    public static final String FIXED_ACT_PREFIX = "fixed-";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ActTypeRepository actTypeRepository;
    private final FixedFeeActRepository fixedFeeActRepository;
    private final VatRateRepository vatRateRepository;
    private final FeeConfigurationService configuration;

    public NotaryFeeService(ActTypeRepository actTypeRepository, FixedFeeActRepository fixedFeeActRepository,
                            VatRateRepository vatRateRepository, FeeConfigurationService configuration) {
        this.actTypeRepository = actTypeRepository;
        this.fixedFeeActRepository = fixedFeeActRepository;
        this.vatRateRepository = vatRateRepository;
        this.configuration = configuration;
    }

    @Transactional(readOnly = true)
    public List<FixedFeeAct> listFixedFeeActs() {
        return fixedFeeActRepository.findAllByOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public FeeCalculationResult calculate(FeeCalculationRequest request) {
        if (request.getActDate() == null) {
            throw new IllegalArgumentException("Data actului este obligatorie.");
        }
        BigDecimal markupPercent = request.getMarkupPercent() == null ? BigDecimal.ZERO : request.getMarkupPercent();
        if (markupPercent.signum() < 0) {
            throw new IllegalArgumentException(
                    "Majorarea nu poate fi negativă: onorariul nu poate coborî sub valoarea din grilă.");
        }
        String act = request.getAct() == null ? "" : request.getAct();
        if (act.startsWith(FIXED_ACT_PREFIX)) {
            FixedFeeAct fixedAct = fixedFeeActRepository.findById(parseId(act, FIXED_ACT_PREFIX))
                    .orElseThrow(() -> new IllegalArgumentException("Actul selectat nu mai există."));
            return calculateFixed(fixedAct, request.getActDate(), markupPercent);
        }
        if (act.startsWith(GRID_ACT_PREFIX)) {
            ActType actType = actTypeRepository.findById(parseId(act, GRID_ACT_PREFIX))
                    .orElseThrow(() -> new IllegalArgumentException("Tipul de act selectat nu mai există."));
            return calculateGrid(actType, request, markupPercent);
        }
        throw new IllegalArgumentException("Alegeți tipul actului.");
    }

    private FeeCalculationResult calculateFixed(FixedFeeAct act, LocalDate actDate, BigDecimal markupPercent) {
        BigDecimal fee = round(act.getAmount());
        BigDecimal markupAmount = round(percentOf(fee, markupPercent));
        BigDecimal netFee = fee.add(markupAmount);
        BigDecimal vatPercent = vatRateOn(actDate);
        BigDecimal vat = round(percentOf(netFee, vatPercent));
        return new FeeCalculationResult(act.getName(), true, actDate,
                null, null, null, null, null,
                null, null, null, fee, false, fee,
                BigDecimal.ZERO, BigDecimal.ZERO, markupPercent, markupAmount, netFee, BigDecimal.ZERO, vatPercent, vat,
                null, null, null, List.of(), netFee.add(vat),
                null, null, List.of(), BigDecimal.ZERO, List.of(), BigDecimal.ZERO);
    }

    private FeeCalculationResult calculateGrid(ActType actType, FeeCalculationRequest request, BigDecimal markupPercent) {
        LocalDate actDate = request.getActDate();
        BigDecimal declaredPrice = request.getDeclaredPrice();
        if (declaredPrice == null || declaredPrice.signum() <= 0) {
            throw new IllegalArgumentException("Prețul declarat trebuie să fie mai mare decât 0.");
        }
        BigDecimal expertiseValue = request.getExpertiseValue();
        if (expertiseValue != null && expertiseValue.signum() < 0) {
            throw new IllegalArgumentException("Valoarea din expertiză nu poate fi negativă.");
        }
        BigDecimal baseValue = round(expertiseValue == null ? declaredPrice : declaredPrice.max(expertiseValue));
        BigDecimal coefficient = actType.getCoefficientPercent();
        BigDecimal reducedBase = round(percentOf(baseValue, coefficient));

        // Notary fee
        BigDecimal feeBase = actType.isCoefficientOnFee() ? reducedBase : baseValue;
        FeeGrid grid = actType.getGrids().stream()
                .filter(g -> !g.getEffectiveFrom().isAfter(actDate))
                .max(Comparator.comparing(FeeGrid::getEffectiveFrom))
                .orElseThrow(() -> new IllegalArgumentException("Nu există o grilă de onorarii în vigoare la data actului pentru „"
                        + actType.getName() + "”."));
        FeeGridBracket bracket = findBracket(grid, feeBase);
        BigDecimal formulaFee = round(bracket.getFixedAmount()
                .add(percentOf(feeBase.subtract(bracket.getLowerBound()), bracket.getPercentage())));
        BigDecimal minimumFee = round(grid.getMinimumFee());
        boolean minimumApplied = formulaFee.compareTo(minimumFee) < 0;
        BigDecimal gridFee = minimumApplied ? minimumFee : formulaFee;

        BigDecimal legalReductionPercent = request.isApplyLegalReduction() ? actType.getLegalReductionPercent() : BigDecimal.ZERO;
        BigDecimal legalReductionAmount = round(percentOf(gridFee, legalReductionPercent));
        BigDecimal reducedFee = gridFee.subtract(legalReductionAmount);
        BigDecimal markupAmount = round(percentOf(reducedFee, markupPercent));
        BigDecimal netFee = reducedFee.add(markupAmount);
        BigDecimal archivingFee = round(actType.getArchivingFee());
        BigDecimal vatPercent = vatRateOn(actDate);
        BigDecimal vat = round(percentOf(netFee.add(archivingFee), vatPercent));

        // OCPI (buyer)
        BigDecimal ocpiBase = null;
        BigDecimal ocpiPercent = null;
        BigDecimal ocpi = null;
        if (actType.isOcpiApplicable()) {
            ocpiBase = actType.isCoefficientOnOcpi() ? reducedBase : baseValue;
            ocpiPercent = configuration.decimalSetting(request.isBuyerLegalEntity()
                    ? FeeConfigurationService.KEY_OCPI_LEGAL_ENTITY_PERCENT
                    : FeeConfigurationService.KEY_OCPI_INDIVIDUAL_PERCENT);
            ocpi = round(percentOf(ocpiBase, ocpiPercent));
        }
        List<FeeLine> buyerExtraFees = extraFees(actType, FeePayer.BUYER);
        BigDecimal buyerTotal = netFee.add(archivingFee).add(vat)
                .add(ocpi == null ? BigDecimal.ZERO : ocpi).add(sum(buyerExtraFees));

        // Transfer tax (seller)
        BigDecimal taxBase = null;
        String taxNote = null;
        List<TaxLine> taxLines = List.of();
        if (!actType.isTransferTaxApplicable()) {
            taxNote = "Nu se datorează impozit pe transfer pentru acest tip de act.";
        } else if (request.isSellerLegalEntity()) {
            taxNote = "Nu se calculează: vânzătorul este persoană juridică.";
        } else if (request.isKinshipExemption() && actType.isKinshipExemptionAllowed()) {
            taxNote = "Nu se calculează: act între soți sau rude până la gradul al III-lea inclusiv.";
        } else {
            taxBase = actType.isCoefficientOnTax() ? reducedBase : baseValue;
            taxLines = taxLines(taxBase, request.getShares(), actDate);
        }
        BigDecimal transferTax = taxLines.stream().map(TaxLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<FeeLine> sellerExtraFees = extraFees(actType, FeePayer.SELLER);
        BigDecimal sellerTotal = transferTax.add(sum(sellerExtraFees));

        return new FeeCalculationResult(actType.getName(), false, actDate,
                round(declaredPrice), expertiseValue == null ? null : round(expertiseValue), baseValue, coefficient, feeBase,
                grid.getEffectiveFrom(),
                new AppliedBracket(bracket.getLowerBound(), bracket.getUpperBound(), bracket.getFixedAmount(), bracket.getPercentage()),
                formulaFee, minimumFee, minimumApplied, gridFee,
                legalReductionPercent, legalReductionAmount, markupPercent, markupAmount, netFee, archivingFee, vatPercent, vat,
                ocpiBase, ocpiPercent, ocpi, buyerExtraFees, buyerTotal,
                taxBase, taxNote, taxLines, transferTax, sellerExtraFees, sellerTotal);
    }

    /** The bracket covering {@code base}: lowerBound &lt; base &lt;= upperBound; the first bracket also covers 0. */
    private static FeeGridBracket findBracket(FeeGrid grid, BigDecimal base) {
        List<FeeGridBracket> brackets = grid.getBrackets().stream()
                .sorted(Comparator.comparing(FeeGridBracket::getLowerBound))
                .toList();
        if (brackets.isEmpty()) {
            throw new IllegalArgumentException("Grila în vigoare nu are tranșe configurate.");
        }
        FeeGridBracket match = brackets.getFirst();
        for (FeeGridBracket bracket : brackets) {
            if (bracket.getLowerBound().compareTo(base) < 0) {
                match = bracket;
            }
        }
        if (match.getUpperBound() != null && base.compareTo(match.getUpperBound()) > 0) {
            throw new IllegalArgumentException("Grila în vigoare nu acoperă valoarea " + FeeConfigurationService.formatLei(base) + ".");
        }
        return match;
    }

    private List<TaxLine> taxLines(BigDecimal taxBase, List<FeeCalculationRequest.ShareRow> shareRows, LocalDate actDate) {
        List<FeeCalculationRequest.ShareRow> shares = shareRows.stream()
                .filter(share -> share != null && !share.isBlank())
                .toList();
        if (shares.isEmpty()) {
            throw new IllegalArgumentException("Introduceți cota-parte și data dobândirii imobilului de către vânzător.");
        }
        int holdingYears = Integer.parseInt(configuration.setting(FeeConfigurationService.KEY_HOLDING_YEARS_THRESHOLD));
        BigDecimal shortRate = configuration.decimalSetting(FeeConfigurationService.KEY_TRANSFER_TAX_SHORT_PERCENT);
        BigDecimal longRate = configuration.decimalSetting(FeeConfigurationService.KEY_TRANSFER_TAX_LONG_PERCENT);
        BigDecimal totalPercent = BigDecimal.ZERO;
        List<TaxLine> lines = new ArrayList<>();
        for (FeeCalculationRequest.ShareRow share : shares) {
            if (share.getPercent() == null || share.getPercent().signum() <= 0 || share.getPercent().compareTo(HUNDRED) > 0) {
                throw new IllegalArgumentException("Fiecare cotă-parte trebuie să fie un procent între 0 și 100.");
            }
            if (share.getAcquiredOn() == null) {
                throw new IllegalArgumentException("Fiecare cotă-parte trebuie să aibă data dobândirii.");
            }
            if (share.getAcquiredOn().isAfter(actDate)) {
                throw new IllegalArgumentException("Data dobândirii nu poate fi după data actului.");
            }
            totalPercent = totalPercent.add(share.getPercent());
            // "held at most N years" -> short rate; strictly more than N years -> long rate
            boolean heldOverThreshold = actDate.isAfter(share.getAcquiredOn().plusYears(holdingYears));
            BigDecimal rate = heldOverThreshold ? longRate : shortRate;
            BigDecimal shareBase = round(percentOf(taxBase, share.getPercent()));
            lines.add(new TaxLine(share.getPercent(), share.getAcquiredOn(), heldOverThreshold, shareBase, rate,
                    round(percentOf(shareBase, rate))));
        }
        if (totalPercent.compareTo(HUNDRED) != 0) {
            throw new IllegalArgumentException("Cotele-părți trebuie să însumeze 100% (acum: "
                    + totalPercent.stripTrailingZeros().toPlainString() + "%).");
        }
        return lines;
    }

    private BigDecimal vatRateOn(LocalDate actDate) {
        return vatRateRepository.findAllByOrderByEffectiveFromAsc().stream()
                .filter(rate -> !rate.getEffectiveFrom().isAfter(actDate))
                .reduce((first, second) -> second)
                .map(VatRate::getRatePercent)
                .orElseThrow(() -> new IllegalArgumentException("Nu există o cotă de TVA în vigoare la data actului."));
    }

    private static List<FeeLine> extraFees(ActType actType, FeePayer payer) {
        return actType.getExtraFees().stream()
                .filter(fee -> fee.getPayer() == payer)
                .map(fee -> new FeeLine(fee.getName(), round(fee.getAmount())))
                .toList();
    }

    private static BigDecimal sum(List<FeeLine> lines) {
        return lines.stream().map(FeeLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long parseId(String act, String prefix) {
        try {
            return Long.parseLong(act.substring(prefix.length()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Alegeți tipul actului.", e);
        }
    }

    private static BigDecimal round(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
