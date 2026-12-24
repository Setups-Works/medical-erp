package com.setupsworks.marunthagam.modules.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.setupsworks.marunthagam.modules.platform.service.ReferenceRefreshService;
import com.setupsworks.marunthagam.modules.platform.service.ReferenceSource;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration.AdminSql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The scheduled reference refresh (PLT-22) on PostgreSQL 17, with the download stubbed. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.platform.reference-refresh.urls.IFSC=https://example.test/IFSC.csv"
})
class ReferenceRefreshIntegrationTest {

    private static final String IFSC = """
            BANK,IFSC,BRANCH,CENTRE,DISTRICT,STATE,ADDRESS
            Test Bank,TEST0000001,Anna Nagar,CHENNAI,CHENNAI,TAMIL NADU,"2nd Avenue, Anna Nagar"
            """;

    @Autowired
    ReferenceRefreshService refresh;

    @Autowired
    AdminSql admin;

    @MockitoBean
    ReferenceSource source;

    @Test
    void loadsOnceSkipsTheSameFileAndKeepsTheListWhenTheSourceFails() throws Exception {
        when(source.fetch(any(), anyLong())).thenAnswer(i -> {
            Path file = Files.createTempFile("ifsc", ".csv");
            Files.writeString(file, IFSC);
            return new ReferenceSource.Fetched(file, null);
        });
        refresh.refresh();
        refresh.refresh();
        assertThat(loads()).isEqualTo(1);

        when(source.fetch(any(), anyLong())).thenThrow(new IOException("The source answered 500"));
        refresh.refresh();
        assertThat(loads()).isEqualTo(1);
    }

    private int loads() {
        return admin.jdbc().queryForObject("select count(*) from reference_dataset_load "
                + "where dataset_code = 'IFSC' and status = 'LOADED' and loaded_by is null", Integer.class);
    }
}
