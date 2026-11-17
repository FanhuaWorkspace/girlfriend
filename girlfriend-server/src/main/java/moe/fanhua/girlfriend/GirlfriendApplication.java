package moe.fanhua.girlfriend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GirlfriendApplication {

    public static void main(String[] args) {
        SpringApplication.run(GirlfriendApplication.class, args);
    }
}
