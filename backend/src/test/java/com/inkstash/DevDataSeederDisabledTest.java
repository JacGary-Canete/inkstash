package com.inkstash;

import com.inkstash.config.DevDataSeeder;
import com.inkstash.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/** Default test settings (app.seed.enabled=false): the seeder must not exist or run. */
@SpringBootTest
class DevDataSeederDisabledTest {

    @Autowired ApplicationContext context;
    @Autowired UserRepository users;

    @Test
    void seederIsNotCreatedAndSeedsNothingWhenFlagIsOff() {
        assertThat(context.getBeanProvider(DevDataSeeder.class).getIfAvailable()).isNull();
        assertThat(users.findByEmail("artist-test@example.com")).isEmpty();
        assertThat(users.findByEmail("client-test@example.com")).isEmpty();
        assertThat(users.findByEmail("client2-test@example.com")).isEmpty();
    }
}
