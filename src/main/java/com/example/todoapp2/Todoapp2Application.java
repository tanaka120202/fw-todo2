package com.example.todoapp2;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@EnableTransactionManagement(order = Ordered.LOWEST_PRECEDENCE - 1)
@SpringBootApplication
public class Todoapp2Application {

	public static void main(String[] args) {
		SpringApplication.run(Todoapp2Application.class, args);
	}

}
