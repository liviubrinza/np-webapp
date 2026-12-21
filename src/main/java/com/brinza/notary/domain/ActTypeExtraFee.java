package com.brinza.notary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** A fixed fee (extras CF, registry fee...) added automatically to every calculation for its act type. */
@Entity
@Table(name = "act_type_extra_fees")
public class ActTypeExtraFee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "act_type_id", nullable = false)
    private ActType actType;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "payer", nullable = false)
    private FeePayer payer;

    protected ActTypeExtraFee() {
    }

    public ActTypeExtraFee(String name, BigDecimal amount, FeePayer payer) {
        this.name = name;
        this.amount = amount;
        this.payer = payer;
    }

    void setActType(ActType actType) {
        this.actType = actType;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public FeePayer getPayer() {
        return payer;
    }
}
