package com.example.caseintake;

import com.example.caseintake.pipeline.PipelineCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.Arrays;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CaseintakeApplication {

	private static final String PIPELINE_COMMAND = "pipeline";

	public static void main(String[] args) {
		if (args.length > 0 && PIPELINE_COMMAND.equals(args[0])) {
			System.exit(PipelineCli.execute(Arrays.copyOfRange(args, 1, args.length)));
		}
		SpringApplication.run(CaseintakeApplication.class, args);
	}

}
