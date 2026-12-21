package com.brinza.notary.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * A grid-priced notarial act (vânzare, donație, ipotecă...) for the Onorarii calculator, with its
 * dated fee grids and the extra fixed fees added automatically to it. Acts priced with a single
 * fixed amount (procuri, declarații...) are {@link FixedFeeAct}s instead.
 */
@Entity
@Table(name = "act_types")
public class ActType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true)
    private String name;

    /** Percentage of max(price, expertise) used as base, e.g. 80 for a donation with lifetime usufruct. */
    @Column(name = "coefficient_percent", nullable = false)
    private BigDecimal coefficientPercent = BigDecimal.valueOf(100);

    @Column(name = "coefficient_on_fee", nullable = false)
    private boolean coefficientOnFee = true;

    @Column(name = "coefficient_on_tax", nullable = false)
    private boolean coefficientOnTax;

    @Column(name = "coefficient_on_ocpi", nullable = false)
    private boolean coefficientOnOcpi;

    @Column(name = "transfer_tax_applicable", nullable = false)
    private boolean transferTaxApplicable;

    /** Whether the "spouses / relatives up to the third degree" transfer-tax exemption exists for this act. */
    @Column(name = "kinship_exemption_allowed", nullable = false)
    private boolean kinshipExemptionAllowed;

    @Column(name = "ocpi_applicable", nullable = false)
    private boolean ocpiApplicable;

    /** Reduction provided by law for some programmes/categories; 0 when there is none. */
    @Column(name = "legal_reduction_percent", nullable = false)
    private BigDecimal legalReductionPercent = BigDecimal.ZERO;

    /** Fixed administering/storage/archiving tariff, added to the fee before VAT; 0 when none. */
    @Column(name = "archiving_fee", nullable = false)
    private BigDecimal archivingFee = BigDecimal.ZERO;

    @OneToMany(mappedBy = "actType", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("effectiveFrom DESC")
    private List<FeeGrid> grids = new ArrayList<>();

    @OneToMany(mappedBy = "actType", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ActTypeExtraFee> extraFees = new ArrayList<>();

    protected ActType() {
    }

    public ActType(String name) {
        this.name = name;
    }

    public void addGrid(FeeGrid grid) {
        grid.setActType(this);
        grids.add(grid);
    }

    public void removeGrid(FeeGrid grid) {
        grids.remove(grid);
    }

    public void replaceExtraFees(List<ActTypeExtraFee> fees) {
        extraFees.clear();
        fees.forEach(fee -> {
            fee.setActType(this);
            extraFees.add(fee);
        });
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getCoefficientPercent() {
        return coefficientPercent;
    }

    public void setCoefficientPercent(BigDecimal coefficientPercent) {
        this.coefficientPercent = coefficientPercent;
    }

    public boolean isCoefficientOnFee() {
        return coefficientOnFee;
    }

    public void setCoefficientOnFee(boolean coefficientOnFee) {
        this.coefficientOnFee = coefficientOnFee;
    }

    public boolean isCoefficientOnTax() {
        return coefficientOnTax;
    }

    public void setCoefficientOnTax(boolean coefficientOnTax) {
        this.coefficientOnTax = coefficientOnTax;
    }

    public boolean isCoefficientOnOcpi() {
        return coefficientOnOcpi;
    }

    public void setCoefficientOnOcpi(boolean coefficientOnOcpi) {
        this.coefficientOnOcpi = coefficientOnOcpi;
    }

    public boolean isTransferTaxApplicable() {
        return transferTaxApplicable;
    }

    public void setTransferTaxApplicable(boolean transferTaxApplicable) {
        this.transferTaxApplicable = transferTaxApplicable;
    }

    public boolean isKinshipExemptionAllowed() {
        return kinshipExemptionAllowed;
    }

    public void setKinshipExemptionAllowed(boolean kinshipExemptionAllowed) {
        this.kinshipExemptionAllowed = kinshipExemptionAllowed;
    }

    public boolean isOcpiApplicable() {
        return ocpiApplicable;
    }

    public void setOcpiApplicable(boolean ocpiApplicable) {
        this.ocpiApplicable = ocpiApplicable;
    }

    public BigDecimal getLegalReductionPercent() {
        return legalReductionPercent;
    }

    public void setLegalReductionPercent(BigDecimal legalReductionPercent) {
        this.legalReductionPercent = legalReductionPercent;
    }

    public BigDecimal getArchivingFee() {
        return archivingFee;
    }

    public void setArchivingFee(BigDecimal archivingFee) {
        this.archivingFee = archivingFee;
    }

    public List<FeeGrid> getGrids() {
        return grids;
    }

    public List<ActTypeExtraFee> getExtraFees() {
        return extraFees;
    }
}
