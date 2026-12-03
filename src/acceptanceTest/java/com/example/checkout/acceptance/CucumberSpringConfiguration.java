package com.example.checkout.acceptance;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Один контекст Spring на прогон Cucumber; состояние хранилищ и часов сбрасывается в {@code @Before}.
 */
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(AcceptanceTestConfig.class)
public class CucumberSpringConfiguration {
}
