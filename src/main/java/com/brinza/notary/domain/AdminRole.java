package com.brinza.notary.domain;

public enum AdminRole {
    ADMIN,
    TECHNICIAN,
    /** Day-to-day staff: Calendar, Programări and Utilitare only - no Configurare, no Statistici. */
    UTILIZATOR
}
