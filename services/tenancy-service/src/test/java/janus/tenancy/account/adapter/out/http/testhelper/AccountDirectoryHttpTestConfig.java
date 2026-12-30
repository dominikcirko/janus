package janus.tenancy.account.adapter.out.http.testhelper;

import janus.common.config.security.TokenVerifierProperties;
import janus.tenancy.config.AccountDirectoryConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestExpectationManager;
import org.springframework.test.web.client.SimpleRequestExpectationManager;
import org.springframework.web.client.RestClient;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenVerifierProperties.class)
@Import(AccountDirectoryConfig.class)
public class AccountDirectoryHttpTestConfig {

    @Bean
    private RequestExpectationManager accountDirectoryRequests() {
        return new SimpleRequestExpectationManager();
    }

    @Bean
    private RestClient.Builder accountDirectoryTestBuilder(RequestExpectationManager requests) {
        var builder = spy(RestClient.builder());
        doReturn(builder).when(builder).clone();
        doAnswer(invocation -> {
            MockRestServiceServer.bindTo(builder).build(requests);
            return invocation.callRealMethod();
        }).when(builder).build();
        return builder;
    }

    @Bean
    private MockRestServiceServer accountDirectoryServer(RestClient.Builder builder, RequestExpectationManager requests) {
        return MockRestServiceServer.bindTo(builder).build(requests);
    }
}
