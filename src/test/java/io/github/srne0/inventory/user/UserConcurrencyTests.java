package io.github.srne0.inventory.user;

import io.github.srne0.inventory.AuthenticatedMockMvcConfiguration;
import io.github.srne0.inventory.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

/**
 * El write skew del último administrador: A da de baja a B y B da de baja a A a la vez. Cada
 * transacción cuenta "2 administradores", ve que sobra uno y actualiza UNA FILA DISTINTA. Sin
 * serializar a quien toca ese conjunto de filas, las dos confirmarían y no quedaría ninguno.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthenticatedMockMvcConfiguration.class})
class UserConcurrencyTests {

    private static final int ROUNDS = 30;
    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ012345";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @AfterEach
    void cleanUp() {
        users.deleteAll();
    }

    private long activeAdmins() {
        return users.findAll().stream().filter(u -> u.getRole() == Role.ADMIN && u.isActive()).count();
    }

    private int deactivate(long id) throws Exception {
        return mockMvc.perform(delete("/api/v1/users/" + id)).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("dos administradores que se dan de baja mutuamente a la vez: uno lo consigue, el otro recibe 409 y siempre queda uno")
    void mutualDeactivationNeverLeavesZeroAdmins() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < ROUNDS; round++) {
                users.deleteAll();
                long a = users.save(new User("admin-a", HASH, Role.ADMIN)).getId();
                long b = users.save(new User("admin-b", HASH, Role.ADMIN)).getId();
                CountDownLatch start = new CountDownLatch(1);

                Future<Integer> aDeactivatesB = executor.submit(() -> {
                    start.await();
                    return deactivate(b);
                });
                Future<Integer> bDeactivatesA = executor.submit(() -> {
                    start.await();
                    return deactivate(a);
                });
                start.countDown();

                List<Integer> statuses = new ArrayList<>();
                statuses.add(aDeactivatesB.get(30, TimeUnit.SECONDS));
                statuses.add(bDeactivatesA.get(30, TimeUnit.SECONDS));
                String outcome = "ronda " + round + ": " + statuses;

                assertThat(statuses).as(outcome).containsExactlyInAnyOrder(204, 409);
                assertThat(activeAdmins()).as(outcome).isEqualTo(1);
            }
        }
    }
}
