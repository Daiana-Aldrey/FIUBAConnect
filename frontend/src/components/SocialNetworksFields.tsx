import type { SocialNetwork } from '../api/profile';

interface Props {
  networks: SocialNetwork[];
  onChange: (networks: SocialNetwork[]) => void;
}

export default function SocialNetworksFields({ networks, onChange }: Props) {
  function updateNetwork(index: number, field: 'name' | 'link', value: string) {
    onChange(
      networks.map((network, i) =>
        i === index ? { ...network, [field]: value } : network
      )
    );
  }

  function removeNetwork(index: number) {
    onChange(networks.filter((_, i) => i !== index));
  }

  function addNetwork() {
    if (networks.length >= 10) return;
    onChange([...networks, { name: '', link: '' }]);
  }

  // Se considera vacía si no hay redes o si todas las agregadas tienen los campos sin texto
  const isSocialEmpty =
    networks.length === 0 ||
    networks.every(
      (network) => !network.name.trim() && !network.link.trim()
    );

  return (
    <section className="personal-networks">
      <div className="title-container">
        <h2>Redes sociales</h2>
        {isSocialEmpty && <span className="opcional-tag">Opcional</span>}
      </div>
      <p>Podés agregar GitHub, LinkedIn u otras redes.</p>

      {networks.map((network, index) => (
        <div className="personal-network-row" key={index}>
          <label>
            Red social
            <input
              value={network.name}
              maxLength={50}
              placeholder="Ej. GitHub"
              onChange={(event) =>
                updateNetwork(index, 'name', event.target.value)
              }
            />
          </label>

          <label>
            Enlace
            <input
              type="url"
              value={network.link}
              maxLength={500}
              placeholder="https://..."
              onChange={(event) =>
                updateNetwork(index, 'link', event.target.value)
              }
            />
          </label>

          <button
            type="button"
            className="personal-network-remove"
            onClick={() => removeNetwork(index)}
          >
            Quitar
          </button>
        </div>
      ))}

      <button
        type="button"
        className="personal-network-add"
        disabled={networks.length >= 10}
        onClick={addNetwork}
      >
        + Agregar red social
      </button>
    </section>
  );
}