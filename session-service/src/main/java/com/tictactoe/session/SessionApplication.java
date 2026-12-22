package com.tictactoe.session;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Game Session Service: runs simulations against the engine and streams moves to the page. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SessionApplication {

  public static void main(String[] args) {
    SpringApplication.run(SessionApplication.class, args);
  }
}
