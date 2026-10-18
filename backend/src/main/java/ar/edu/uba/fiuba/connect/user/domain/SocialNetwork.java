package ar.edu.uba.fiuba.connect.user.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "social_networks")
public class SocialNetwork {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "personal_data_id", nullable = false)
    private PersonalData personalData;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, length = 500)
    private String url;

    protected SocialNetwork() {
    }

    public static SocialNetwork create(PersonalData owner, String name, String url) {
        SocialNetwork network = new SocialNetwork();
        network.personalData = owner;
        network.name = name;
        network.url = url;
        return network;
    }

    public String getName() { return name; }
    public String getUrl() { return url; }
}
