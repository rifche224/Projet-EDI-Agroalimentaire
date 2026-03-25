package fr.dupont.edi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


@SpringBootApplication
@ComponentScan(basePackages = "fr.dupont.edi")
@EnableScheduling
public class EdiApplication {
    private static final Logger logger = LoggerFactory.getLogger(EdiApplication.class);
    public static void main(String[] args) {
        try {
            SpringApplication.run(EdiApplication.class, args);
            logger.info("EDI Gateway started successfully");
        } catch (Exception e) {
            logger.error("Failed to start EDI Gateway", e);
            System.exit(1);
        }
    }
}
