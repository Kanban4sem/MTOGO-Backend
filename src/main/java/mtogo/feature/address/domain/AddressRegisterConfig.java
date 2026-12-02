package mtogo.feature.address.domain;

import java.net.http.HttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Slf4j
@Configuration
public class AddressRegisterConfig
{
    // The load-test window script looks for this line before k6 starts.
    static final String REGISTER_OFF_MESSAGE = "Address register check is off";

    @Bean
    public IAddressRegister addressRegister(AddressRegisterProperties properties)
    {
        if (!properties.hasApiKey())
        {
            log.info("{}: ADDRESS_REGISTER_API_KEY is not set, so addresses are checked only for a house number",
                    REGISTER_OFF_MESSAGE);
            return new SwitchedOffAddressRegister();
        }
        return new DanskAdresseApiRegister(restClient(properties), properties.apiKey());
    }

    static RestClient.Builder restClient(AddressRegisterProperties properties)
    {
        HttpClient client = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(properties.timeout());
        return RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requests);
    }
}
