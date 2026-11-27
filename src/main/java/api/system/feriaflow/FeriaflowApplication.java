package api.system.feriaflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FeriaflowApplication {

	public static void main(String[] args) {
		SpringApplication.run(FeriaflowApplication.class, args);
	}

}
