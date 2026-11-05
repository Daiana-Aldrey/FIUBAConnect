package ar.edu.uba.fiuba.connect.reviews.community;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.HashMap;
import java.util.Map;

@ConfigurationProperties("community-guide")
public class CommunityGuideProperties {
    private String documentId = "1oeEuieZ5gfdVL36f1WZh88eMt8ICql4JAwYLe9Fxn7M";
    private String careerCode = "036";
    private String planCode = "2023";
    private Map<String, String> subjectAliases = new HashMap<>();
    private Map<String, String> chairAliases = new HashMap<>();
    public String getDocumentId() { return documentId; }
    public void setDocumentId(String value) { documentId = value; }
    public String getCareerCode() { return careerCode; }
    public void setCareerCode(String value) { careerCode = value; }
    public String getPlanCode() { return planCode; }
    public void setPlanCode(String value) { planCode = value; }
    public Map<String,String> getSubjectAliases() { return subjectAliases; }
    public void setSubjectAliases(Map<String,String> value) { subjectAliases = value; }
    public Map<String,String> getChairAliases() { return chairAliases; }
    public void setChairAliases(Map<String,String> value) { chairAliases = value; }
    public String sourceUrl() {
        if (documentId == null || !documentId.matches("[A-Za-z0-9_-]{10,150}"))
            throw new IllegalArgumentException("Identificador de documento comunitario inválido");
        return "https://docs.google.com/document/d/" + documentId + "/edit?tab=t.0";
    }
}
