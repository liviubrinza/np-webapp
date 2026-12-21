package com.brinza.notary.config.seeders;

import com.brinza.notary.config.properties.FeeScheduleSeedProperties;
import com.brinza.notary.domain.ActType;
import com.brinza.notary.domain.ActTypeExtraFee;
import com.brinza.notary.domain.FeeGrid;
import com.brinza.notary.domain.FeeGridBracket;
import com.brinza.notary.domain.FixedFeeAct;
import com.brinza.notary.domain.SystemSetting;
import com.brinza.notary.domain.VatRate;
import com.brinza.notary.repository.ActTypeRepository;
import com.brinza.notary.repository.FixedFeeActRepository;
import com.brinza.notary.repository.SystemSettingRepository;
import com.brinza.notary.repository.VatRateRepository;
import com.brinza.notary.service.FeeConfigurationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Creates the Onorarii calculator's initial configuration from {@code fee-schedule.yml}, create-
 * missing-only: scalar settings by key, act types and fixed-fee acts by name (a new act type gets
 * its grids and extra fees with it), and the VAT history only while that table is empty. Never
 * overwrites anything - the Configurare &gt; Onorarii page is the live source of truth.
 */
@Component
public class FeeScheduleSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(FeeScheduleSeeder.class);

    private final FeeScheduleSeedProperties properties;
    private final SystemSettingRepository systemSettingRepository;
    private final ActTypeRepository actTypeRepository;
    private final FixedFeeActRepository fixedFeeActRepository;
    private final VatRateRepository vatRateRepository;

    public FeeScheduleSeeder(FeeScheduleSeedProperties properties, SystemSettingRepository systemSettingRepository,
                             ActTypeRepository actTypeRepository, FixedFeeActRepository fixedFeeActRepository,
                             VatRateRepository vatRateRepository) {
        this.properties = properties;
        this.systemSettingRepository = systemSettingRepository;
        this.actTypeRepository = actTypeRepository;
        this.fixedFeeActRepository = fixedFeeActRepository;
        this.vatRateRepository = vatRateRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        Map.of(
                FeeConfigurationService.KEY_TRANSFER_TAX_SHORT_PERCENT, properties.transferTaxShortPercent().toPlainString(),
                FeeConfigurationService.KEY_TRANSFER_TAX_LONG_PERCENT, properties.transferTaxLongPercent().toPlainString(),
                FeeConfigurationService.KEY_HOLDING_YEARS_THRESHOLD, Integer.toString(properties.holdingYearsThreshold()),
                FeeConfigurationService.KEY_OCPI_INDIVIDUAL_PERCENT, properties.ocpiIndividualPercent().toPlainString(),
                FeeConfigurationService.KEY_OCPI_LEGAL_ENTITY_PERCENT, properties.ocpiLegalEntityPercent().toPlainString()
        ).forEach((key, value) -> {
            if (systemSettingRepository.findBySettingKey(key).isEmpty()) {
                SystemSetting setting = new SystemSetting(key);
                setting.setSettingValue(value);
                systemSettingRepository.save(setting);
                log.debug("Seeded fee setting {}={}", key, value);
            }
        });
        if (vatRateRepository.count() == 0) {
            properties.vatRates().forEach(rate -> vatRateRepository.save(new VatRate(rate.effectiveFrom(), rate.ratePercent())));
            log.debug("Seeded {} VAT rates", properties.vatRates().size());
        }
        for (FeeScheduleSeedProperties.FixedFeeAct act : properties.fixedFeeActs()) {
            if (fixedFeeActRepository.findByName(act.name()).isEmpty()) {
                fixedFeeActRepository.save(new FixedFeeAct(act.name(), act.amount()));
                log.debug("Seeded fixed-fee act {}", act.name());
            }
        }
        for (FeeScheduleSeedProperties.ActType definition : properties.actTypes()) {
            if (actTypeRepository.findByName(definition.name()).isEmpty()) {
                actTypeRepository.save(toActType(definition));
                log.debug("Seeded act type {}", definition.name());
            }
        }
    }

    private ActType toActType(FeeScheduleSeedProperties.ActType definition) {
        ActType actType = new ActType(definition.name());
        actType.setCoefficientPercent(definition.coefficientPercent() == null ? BigDecimal.valueOf(100) : definition.coefficientPercent());
        actType.setCoefficientOnFee(definition.coefficientOnFee());
        actType.setCoefficientOnTax(definition.coefficientOnTax());
        actType.setCoefficientOnOcpi(definition.coefficientOnOcpi());
        actType.setTransferTaxApplicable(definition.transferTaxApplicable());
        actType.setKinshipExemptionAllowed(definition.kinshipExemptionAllowed());
        actType.setOcpiApplicable(definition.ocpiApplicable());
        actType.setLegalReductionPercent(definition.legalReductionPercent() == null ? BigDecimal.ZERO : definition.legalReductionPercent());
        actType.setArchivingFee(definition.archivingFee() == null ? BigDecimal.ZERO : definition.archivingFee());
        actType.replaceExtraFees(definition.extraFees() == null ? List.of() : definition.extraFees().stream()
                .map(fee -> new ActTypeExtraFee(fee.name(), fee.amount(), fee.payer()))
                .toList());
        List<FeeScheduleSeedProperties.Grid> grids = definition.grids() == null || definition.grids().isEmpty()
                ? List.of(properties.defaultGrid())
                : definition.grids();
        for (FeeScheduleSeedProperties.Grid gridDefinition : grids) {
            FeeGrid grid = new FeeGrid(gridDefinition.effectiveFrom(), gridDefinition.minimumFee());
            grid.replaceBrackets(gridDefinition.brackets().stream()
                    .map(b -> new FeeGridBracket(b.lowerBound(), b.upperBound(), b.fixedAmount(), b.percentage()))
                    .toList());
            actType.addGrid(grid);
        }
        return actType;
    }
}
