package ma.wisd.formalink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConverterTest {
    @Test
    void jsonAndYamlExamplesDescribeTheSameStudent() throws IOException {
        ObjectMapper jsonMapper = new ObjectMapper();
        YAMLMapper yamlMapper = new YAMLMapper();

        JsonNode jsonStudent = jsonMapper.readTree(new File("examples/etudiant.json"));
        JsonNode yamlStudent = yamlMapper.readTree(new File("examples/etudiant.yaml"));

        assertEquals(jsonStudent, yamlStudent);
    }
}
