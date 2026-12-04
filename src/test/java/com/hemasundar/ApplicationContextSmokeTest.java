package com.hemasundar;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.testng.AbstractTestNGSpringContextTests;
import org.springframework.test.web.servlet.MockMvc;
import org.testng.annotations.Test;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "supabase.url=",
        "supabase.anon-key=",
        "supabase.service-role-key=",
        "supabase.iv-min-records=20",
        "earnings.cache-validity-days=5",
        "telegram.enabled=false",
        "schwab.refresh-token=dummy",
        "schwab.app-key=dummy",
        "schwab.app-secret=dummy",
        "finnhub.api-key=dummy",
        "fmp.api-key=dummy",
        "schwab.api.parallel-threads=2",
        "schwab.api.rate-limit-pause-ms=1000",
        "securities.wiki.cache-hours=24",
        "security.allowed-emails=admin@example.com",
        "security.readonly-emails=viewer@example.com",
        "spring.web.resources.chain.strategy.content.enabled=true",
        "spring.web.resources.chain.strategy.content.paths=/css/**,/style.css"
})
public class ApplicationContextSmokeTest extends AbstractTestNGSpringContextTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    public void testStaticAssetsAndExceptionMapping() throws Exception {
        mockMvc.perform(get("/favicon.ico"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/favicon.svg"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<svg")));

        mockMvc.perform(get("/style.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("@layer")));

        mockMvc.perform(get("/non-existent-static-resource.xyz"))
                .andExpect(status().isNotFound());
    }
}
