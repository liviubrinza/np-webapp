package com.brinza.notary.repository;

import com.brinza.notary.domain.SystemSetting;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class SystemSettingRepositoryTest {

    @Autowired
    private SystemSettingRepository repository;

    @Test
    void findBySettingKeyReturnsMatch() {
        SystemSetting setting = new SystemSetting("mail.enabled");
        setting.setSettingValue("true");
        repository.saveAndFlush(setting);

        assertThat(repository.findBySettingKey("mail.enabled")).isPresent();
        assertThat(repository.findBySettingKey("unknown.key")).isEmpty();
    }

    @Test
    void duplicateSettingKeyViolatesUniqueConstraint() {
        SystemSetting first = new SystemSetting("mail.enabled");
        first.setSettingValue("true");
        repository.saveAndFlush(first);

        SystemSetting duplicate = new SystemSetting("mail.enabled");
        duplicate.setSettingValue("false");

        assertThatThrownBy(() -> repository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
