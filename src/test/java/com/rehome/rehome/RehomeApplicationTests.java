package com.rehome.rehome;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RehomeApplicationTests {

	@Autowired
	ApplicationContext context;

	@Test
	void contextLoads() {
	}

	// spring.jpa.open-in-view=false (application.yml): a request must not hold a DB connection while it
	// waits on AI try-on / GHN / payment gateways. Re-enabling it would silently bring that back.
	@Test
	void openEntityManagerInViewIsDisabled() {
		assertThat(context.getBeansOfType(OpenEntityManagerInViewInterceptor.class)).isEmpty();
	}

}
