package com.brinza.notary.repository;

import com.brinza.notary.domain.AdminRole;
import com.brinza.notary.domain.AdminUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class AdminUserRepositoryTest {

    @Autowired
    private AdminUserRepository repository;

    @Test
    void findByUsernameReturnsMatchingUser() {
        repository.save(new AdminUser("titi", "hash", "Titi Full Name", AdminRole.TECHNICIAN));

        assertThat(repository.findByUsername("titi")).isPresent();
        assertThat(repository.findByUsername("ghost")).isEmpty();
    }

    @Test
    void findAllByOrderByUsernameAscSortsAlphabetically() {
        repository.save(new AdminUser("zed", "hash", "Zed Full Name", AdminRole.ADMIN));
        repository.save(new AdminUser("alpha", "hash", "Alpha Full Name", AdminRole.ADMIN));

        List<AdminUser> all = repository.findAllByOrderByUsernameAsc();

        assertThat(all).extracting(AdminUser::getUsername).containsExactly("alpha", "zed");
    }
}
