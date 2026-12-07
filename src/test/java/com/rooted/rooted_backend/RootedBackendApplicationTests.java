package com.rooted.rooted_backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import com.rooted.rooted_backend.subscription.Subscription;
import com.rooted.rooted_backend.subscription.SubscriptionRepository;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest
class RootedBackendApplicationTests extends NeonDatabaseIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SubscriptionRepository subscriptionRepository;

	@Test
	void healthAndCatalogEndpointsAreAvailable() throws Exception {
		mockMvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ok"));

		mockMvc.perform(get("/api/catalog/instruments/yal"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("YĀL"));
	}

	@Test
	void subscriptionRequiresAValidEmail() throws Exception {
		mockMvc.perform(post("/api/subscriptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Asha\",\"email\":\"not-an-email\",\"interest\":\"archives\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.email").exists());
	}

	@Test
	void subscriptionIsCreatedAndDuplicateEmailsAreRejected() throws Exception {
		String body = "{\"name\":\"Asha\",\"email\":\"asha@example.com\",\"interest\":\"archives\"}";
		long countBefore = subscriptionRepository.count();

		mockMvc.perform(post("/api/subscriptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.message").value("Thank you. Your subscription request has been received."));

		Subscription saved = subscriptionRepository.findByEmail("asha@example.com").orElseThrow();
		org.junit.jupiter.api.Assertions.assertEquals("Asha", saved.getName());
		org.junit.jupiter.api.Assertions.assertEquals("archives", saved.getInterest());
		org.junit.jupiter.api.Assertions.assertNotNull(saved.getSubscribedAt());
		org.junit.jupiter.api.Assertions.assertEquals("ACTIVE", saved.getStatus());
		org.junit.jupiter.api.Assertions.assertNotNull(saved.getUpdatedAt());

		mockMvc.perform(post("/api/subscriptions")
				.contentType(MediaType.APPLICATION_JSON)
				.content(body.replace("asha@example.com", "ASHA@example.com")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("Thank you. Your subscription request has been received."));
		org.junit.jupiter.api.Assertions.assertEquals(countBefore + 1, subscriptionRepository.count());
	}

}
