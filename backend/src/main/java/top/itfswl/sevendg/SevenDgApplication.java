package top.itfswl.sevendg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class SevenDgApplication {

    public static void main(String[] args) {
        SpringApplication.run(SevenDgApplication.class, args);
    }
}
