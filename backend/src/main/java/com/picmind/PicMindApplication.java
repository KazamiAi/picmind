package com.picmind;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync
@EnableScheduling
@MapperScan("com.picmind.mapper")
@SpringBootApplication
public class PicMindApplication {
    public static void main(String[] args) {
        SpringApplication.run(PicMindApplication.class, args);
    }
}
