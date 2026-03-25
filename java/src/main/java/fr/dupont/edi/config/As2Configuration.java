package fr.dupont.edi.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.web.filter.CommonsRequestLoggingFilter;

@Configuration
public class As2Configuration {

    @Bean
    // Configure a request logging filter to log incoming AS2 requests
    public FilterRegistrationBean<CommonsRequestLoggingFilter> loggingFilter() { 
        
        FilterRegistrationBean<CommonsRequestLoggingFilter> registrationBean
                = new FilterRegistrationBean<>();

        CommonsRequestLoggingFilter loggingFilter = new CommonsRequestLoggingFilter();

        loggingFilter.setIncludeClientInfo(true);
        loggingFilter.setIncludeQueryString(true);
        loggingFilter.setIncludePayload(false);  // Don't log request body (EDI MESSAGES))
        loggingFilter.setMaxPayloadLength(1024);  // Limit payload logging to 1KB

        registrationBean.setFilter(loggingFilter); // add the filter to the registration bean
        registrationBean.addUrlPatterns("/as2/*"); // Apply filter to AS2 endpoints only

        return registrationBean;
    }
    
}
