package com.store;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

@SpringBootApplication
public class StoreApplication {

    public static void main(String[] args) {
        loadDotEnv();
        SpringApplication.run(StoreApplication.class, args);
    }

    private static void loadDotEnv() {
        File[] possibleFiles = new File[]{
            new File(".env"),
            new File("../.env"),
            new File("backend/.env")
        };
        for (int i = 0; i < possibleFiles.length; i++) {
            File f = possibleFiles[i];
            if (f.exists() && f.isFile()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        line = line.trim();
                        if (line.isEmpty() || line.startsWith("#")) {
                            continue;
                        }
                        int eqIdx = line.indexOf('=');
                        if (eqIdx > 0) {
                            String key = line.substring(0, eqIdx).trim();
                            String val = line.substring(eqIdx + 1).trim();
                            if (val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2) {
                                val = val.substring(1, val.length() - 1);
                            }
                            if (System.getProperty(key) == null && System.getenv(key) == null) {
                                System.setProperty(key, val);
                            }
                        }
                    }
                    break;
                } catch (Exception e) {
                    System.err.println("Failed to read .env file: " + e.getMessage());
                }
            }
        }
    }
}
