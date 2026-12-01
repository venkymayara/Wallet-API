package com.example.wallet;

import com.example.wallet.service.WalletService;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class WalletPersistenceTest {
    @TempDir
    Path directory;

    @Test
    void balancesSurviveClosingAndReopeningTheApplication() {
        String url = "jdbc:h2:file:" + directory.resolve("wallet").toString().replace('\\', '/')
                + ";DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000";
        UUID from;
        UUID to;
        try (var context = start(url)) {
            var wallet = context.getBean(WalletService.class);
            from = wallet.createAccount().id();
            to = wallet.createAccount().id();
            wallet.deposit(from, 500);
            wallet.transfer(from, to, 125);
        }
        try (var context = start(url)) {
            var wallet = context.getBean(WalletService.class);
            assertThat(wallet.getAccount(from).balance()).isEqualTo(375);
            assertThat(wallet.getAccount(to).balance()).isEqualTo(125);
        }
    }

    private ConfigurableApplicationContext start(String url) {
        return new SpringApplicationBuilder(WalletApplication.class)
                .web(WebApplicationType.NONE)
                .run("--spring.datasource.url=" + url, "--spring.main.banner-mode=off", "--logging.level.root=WARN");
    }
}
