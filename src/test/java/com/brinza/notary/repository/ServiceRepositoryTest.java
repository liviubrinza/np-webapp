package com.brinza.notary.repository;

import com.brinza.notary.domain.Service;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class ServiceRepositoryTest {

    @Autowired
    private ServiceRepository repository;

    @Test
    void findByActiveTrueExcludesInactiveServices() {
        Service active = new Service(30, true);
        active.setCode("active-code");
        Service inactive = new Service(30, false);
        inactive.setCode("inactive-code");
        repository.save(active);
        repository.save(inactive);

        List<Service> result = repository.findByActiveTrue();

        assertThat(result).extracting(Service::getCode).containsExactly("active-code");
    }

    @Test
    void findByCodeReturnsMatch() {
        Service service = new Service(30, true);
        service.setCode("some-code");
        repository.save(service);

        assertThat(repository.findByCode("some-code")).isPresent();
        assertThat(repository.findByCode("unknown-code")).isEmpty();
    }
}
