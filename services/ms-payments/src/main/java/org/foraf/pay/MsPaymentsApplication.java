package org.foraf.pay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MsPaymentsApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsPaymentsApplication.class, args);
    }
}
