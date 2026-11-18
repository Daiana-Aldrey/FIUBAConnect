package ar.edu.uba.fiuba.connect.user.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "personal_data")
public class PersonalData {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "institutional_email", nullable = false, unique = true)
    private String institutionalEmail;

    @Column(length = 30)
    private String padron;

    @Column(name = "first_name", length = 30)
    private String firstName;

    @Column(name = "last_name", length = 30)
    private String lastName;

    @Column(name = "career_code", length = 3)
    private String careerCode;

    @Column(length = 30)
    private String phone;

    @Column(length = 300)
    private String bio;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    protected PersonalData() {
    }

    public Long getId() { return id; }
    public User getUser() { return user; }

    public static PersonalData create(User user, String institutionalEmail, String firstName, String lastName) {
        PersonalData data = new PersonalData();
        data.user = user;
        data.institutionalEmail = institutionalEmail;
        data.firstName = firstName != null ? firstName.trim() : null;
        data.lastName = lastName != null ? lastName.trim() : null;
        return data;
    }

    public void update(String firstName, String lastName, String careerCode, String phone, String bio) {
        this.firstName = firstName.trim();
        this.lastName = lastName.trim();
        this.careerCode = careerCode;
        this.phone = normalize(phone);
        this.bio = normalize(bio);
    }

    public void setAvatarUrl(String avatarUrl) {
            this.avatarUrl = avatarUrl;
        }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public void setPadron(String padron) {
        this.padron = padron;
    }

    public String getInstitutionalEmail() { return institutionalEmail; }
    public String getPadron() { return padron; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getCareerCode() { return careerCode; }
    public String getPhone() { return phone; }
    public String getBio() { return bio; }
    public String getAvatarUrl() { return avatarUrl; }
}
