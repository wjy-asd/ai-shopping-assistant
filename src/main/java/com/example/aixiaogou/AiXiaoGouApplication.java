package com.example.aixiaogou;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;


@SpringBootApplication
@MapperScan("com.example.aixiaogou.mapper")
@EnableScheduling
public class AiXiaoGouApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiXiaoGouApplication.class, args);
    }
}
