import { useState, useEffect, useRef, type ChangeEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import OnboardingLayout from '../components/OnboardingLayout';
import { SUCCESS_TOAST_DURATION, useAutoDismiss } from '../hooks/useAutoDismiss';
import { Icon, type IconName } from '../components/Icons';
import { fetchPersonalProfile, resolveAvatarUrl, saveAvatar, uploadAvatar } from '../api/profile';

import "../styles/avatarStep.css";

// --- Colecciones de Estilo ---
const AVATAR_STYLES = [
  { id: 'avataaars', label: 'Personajes', icon: 'users' },
  { id: 'bottts', label: 'Robots', icon: 'forum' },
  { id: 'notionists', label: 'Minimal', icon: 'book' },
  { id: 'lorelei', label: 'Ilustrado', icon: 'grid' },
  { id: 'custom', label: 'Foto Propia', icon: 'building' },
] as const;

type AvatarStyleId = typeof AVATAR_STYLES[number]['id'];

const SKIN_COLORS = ['ffdbb4', 'edb98a', 'd08b5b', '614335', 'f8d25c'];

const EXPRESSIONS = [
  { emoji: '😊', mouth: 'smile', eyes: 'happy' },
  { emoji: '😉', mouth: 'twinkle', eyes: 'wink' },
  { emoji: '😐', mouth: 'serious', eyes: 'default' },
  { emoji: '😍', mouth: 'smile', eyes: 'hearts' },
  { emoji: '😜', mouth: 'tongue', eyes: 'winkWacky' },
];

const CLOTHING_LIST = [
  'blazerAndShirt',
  'collarAndSweater',
  'graphicShirt',
  'hoodie',
  'overall',
  'shirtCrewNeck',
  'shirtScoopNeck',
  'shirtVNeck',
];

// Cejas de DiceBear avataaars (independientes del género)
const EYEBROWS_LIST = [
  'default',
  'defaultNatural',
  'flatNatural',
  'raisedExcited',
  'raisedExcitedNatural',
  'sadConcerned',
  'sadConcernedNatural',
  'unibrowNatural',
  'upDown',
  'upDownNatural',
  'angry',
  'angryNatural',
  'frownNatural',
];

const GLASSES_LIST = [
  'prescription01',
  'prescription02',
  'kurt',
  'round',
  'sunglasses',
  'wayfarers',
  'eyepatch',
];

const HATS_LIST = [
  'hat',
  'turban',
  'winterHat1',
  'winterHat02',
  'winterHat03',
  'winterHat04',
];

const FACIAL_HAIR_LIST = [
  'beardLight',
  'beardMedium',
  'beardMajestic',
  'moustacheMagnum',
];

const AVATAAARS_FEMALE_HAIR = [
  'bigHair',
  'bob',
  'bun',
  'curly',
  'curvy',
  'dreads',
  'frida',
  'fro',
  'froBand',
  'longButNotTooLong',
  'miaWallace',
  'straight01',
  'straight02',
  'straightAndStrand',
];

const AVATAAARS_MALE_HAIR = [
  'dreads01',
  'dreads02',
  'frizzle',
  'shaggy',
  'shaggyMullet',
  'shortCurly',
  'shortFlat',
  'shortRound',
  'shortWaved',
  'sides',
  'theCaesar',
  'theCaesarAndSidePart',
];

const AVATAAARS_ALL_HAIR = [...AVATAAARS_FEMALE_HAIR, ...AVATAAARS_MALE_HAIR];

// Valores con los que arranca el constructor (también se usan para descartar una edición)
const DEFAULTS = {
  style: 'avataaars' as AvatarStyleId,
  bgColor: '10b981',
  skinColor: 'edb98a',
  hatColor: 'ff5c5c',
  glassesColor: '262e33',
  facialHairColor: '2c1b18',
  glassesStep: 1,
};

/**
 * Guarda el avatar en el backend y devuelve la URL con la que quedó guardado.
 * Una foto propia se sube como archivo (no entra como data URL en la base).
 */
async function persistAvatarToBackend(avatarUrl: string, customFile: File | null): Promise<string> {
  if (customFile) {
    const { avatarUrl: uploadedUrl } = await uploadAvatar(customFile);
    const resolved = resolveAvatarUrl(uploadedUrl);
    if (!resolved) return avatarUrl;
    const separator = resolved.includes('?') ? '&' : '?';
    return `${resolved}${separator}v=${Date.now()}`;
  }
  await saveAvatar(avatarUrl);
  return avatarUrl;
}

interface AvatarStepProps {
  onboarding?: boolean;
  initialAvatarUrl?: string | null;
  onAvatarSaved?: (avatarUrl: string | null) => void;
}

export default function AvatarStep({
  onboarding = true,
  initialAvatarUrl,
  onAvatarSaved,
}: AvatarStepProps) {
  const navigate = useNavigate();

  // --- Pestañas y Estados ---
  const [activeTab, setActiveTab] = useState<'general' | 'aspecto' | 'accesorios'>('general');
  const [avatarStyle, setAvatarStyle] = useState<AvatarStyleId>(DEFAULTS.style);
  const [avatarIndex, setAvatarIndex] = useState(0);
  const [gender, setGender] = useState<'all' | 'female' | 'male'>('all');
  const [saving, setSaving] = useState(false);
  // En el perfil se muestra el avatar guardado sin poder tocarlo hasta apretar "Editar"
  const [editing, setEditing] = useState(onboarding);
  const [savedAvatarUrl, setSavedAvatarUrl] = useState<string | null>(null);
  const [backendAvatarUrl, setBackendAvatarUrl] = useState<string | null>(null);
  const skipNextDebounceRef = useRef(true);
  const [saveSuccess, setSaveSuccess] = useAutoDismiss('', SUCCESS_TOAST_DURATION);

  // Foto subida
  const [customImageUrl, setCustomImageUrl] = useState<string | null>(null);
  const [customImageFile, setCustomImageFile] = useState<File | null>(null);
  const [uploadError, setUploadError] = useAutoDismiss<string | null>(null);

  // Colores (Hex sin '#')
  const [bgColor, setBgColor] = useState(DEFAULTS.bgColor);
  const [skinColor, setSkinColor] = useState(DEFAULTS.skinColor);
  const [hatColor, setHatColor] = useState(DEFAULTS.hatColor);
  const [glassesColor, setGlassesColor] = useState(DEFAULTS.glassesColor);
  const [facialHairColor, setFacialHairColor] = useState(DEFAULTS.facialHairColor);

  // Índices
  const [hairIndex, setHairIndex] = useState(0);
  const [clothingIndex, setClothingIndex] = useState(0);
  const [eyebrowIndex, setEyebrowIndex] = useState(0);
  const [expressionIndex, setExpressionIndex] = useState(0);

  // Accesorios
  const [glassesStep, setGlassesStep] = useState(DEFAULTS.glassesStep);
  const [hatStep, setHatStep] = useState(0);
  const [facialHairStep, setFacialHairStep] = useState(0);

  const colorPresets: Record<string, string> = {
    sage: '10b981',
    blue: 'bde0fe',
    violet: 'e2c0ff',
    coral: 'ffc8b8',
  };

  const handleImageUpload = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    setUploadError(null);
    if (!file) return;

    if (!['image/jpeg', 'image/png', 'image/jpg'].includes(file.type)) {
      setUploadError('Formato no permitido. Solo JPG o PNG.');
      return;
    }

    if (file.size > 2 * 1024 * 1024) {
      setUploadError('El archivo supera los 2 MB permitidos.');
      return;
    }

    const reader = new FileReader();
    reader.onload = (e) => {
      if (e.target?.result) {
        setCustomImageUrl(e.target.result as string);
        setCustomImageFile(file);
      }
    };
    reader.readAsDataURL(file);
  };

  const restoreFromUrl = (savedUrl: string) => {
    if (!savedUrl) return;

    
    if (!savedUrl.startsWith('https://api.dicebear.com/')) {
      setAvatarStyle('custom');
      setCustomImageUrl(resolveAvatarUrl(savedUrl));
      return;
    }

    try {
      const urlObj = new URL(savedUrl);
      const pathParts = urlObj.pathname.split('/'); // Ej: ["", "9.x", "avataaars", "svg"]
      const styleFromUrl = pathParts[2] as AvatarStyleId;

      if (styleFromUrl && AVATAR_STYLES.some((s) => s.id === styleFromUrl)) {
        setAvatarStyle(styleFromUrl);
      }

      const params = urlObj.searchParams;

      // Restaurar índice / semilla
      const seed = params.get('seed') || '';
      if (seed.startsWith('user_')) {
        const idx = parseInt(seed.replace('user_', ''), 10);
        if (!isNaN(idx)) setAvatarIndex(idx);
      }

      // Colores
      const bg = params.get('backgroundColor');
      if (bg) setBgColor(bg);

      const skin = params.get('skinColor');
      if (skin) setSkinColor(skin);

      const hatCol = params.get('hatColor');
      if (hatCol) setHatColor(hatCol);

      const accCol = params.get('accessoriesColor');
      if (accCol) setGlassesColor(accCol);

      const fhCol = params.get('facialHairColor');
      if (fhCol) setFacialHairColor(fhCol);

      // Expresión facial (boca y ojos)
      const mouth = params.get('mouth');
      const eyes = params.get('eyes');
      if (mouth || eyes) {
        const expIdx = EXPRESSIONS.findIndex((e) => e.mouth === mouth && e.eyes === eyes);
        if (expIdx !== -1) setExpressionIndex(expIdx);
      }

      // Vestimenta
      const clothing = params.get('clothing');
      if (clothing) {
        const cIdx = CLOTHING_LIST.indexOf(clothing);
        if (cIdx !== -1) setClothingIndex(cIdx);
      }

      // Cejas
      const eyebrows = params.get('eyebrows');
      if (eyebrows) {
        const eyeIdx = EYEBROWS_LIST.indexOf(eyebrows);
        if (eyeIdx !== -1) setEyebrowIndex(eyeIdx);
      }

      // Sombrero o Cabello
      const top = params.get('top');
      if (top) {
        const hatIdx = HATS_LIST.indexOf(top);
        if (hatIdx !== -1) {
          setHatStep(hatIdx + 1);
        } else {
          setHatStep(0);
          const hairIdx = AVATAAARS_ALL_HAIR.indexOf(top);
          if (hairIdx !== -1) setHairIndex(hairIdx);
        }
      }

      // Anteojos
      const acc = params.get('accessories');
      if (acc) {
        const accIdx = GLASSES_LIST.indexOf(acc);
        if (accIdx !== -1) setGlassesStep(accIdx + 1);
      } else if (params.get('accessoriesProbability') === '0') {
        setGlassesStep(0);
      }

      // Barba / Vello facial
      const fh = params.get('facialHair');
      if (fh) {
        const fhIdx = FACIAL_HAIR_LIST.indexOf(fh);
        if (fhIdx !== -1) setFacialHairStep(fhIdx + 1);
      } else if (params.get('facialHairProbability') === '0') {
        setFacialHairStep(0);
      }
    } catch (err) {
      console.error('Error al parsear el avatar guardado:', err);
    }
  };

  const resetBuilder = () => {
    setActiveTab('general');
    setAvatarStyle(DEFAULTS.style);
    setAvatarIndex(0);
    setGender('all');
    setCustomImageUrl(null);
    setCustomImageFile(null);
    setUploadError(null);
    setBgColor(DEFAULTS.bgColor);
    setSkinColor(DEFAULTS.skinColor);
    setHatColor(DEFAULTS.hatColor);
    setGlassesColor(DEFAULTS.glassesColor);
    setFacialHairColor(DEFAULTS.facialHairColor);
    setHairIndex(0);
    setClothingIndex(0);
    setEyebrowIndex(0);
    setExpressionIndex(0);
    setGlassesStep(DEFAULTS.glassesStep);
    setHatStep(0);
    setFacialHairStep(0);
  };

  // Deja el constructor tal como quedó guardado el avatar (o vacío si no hay ninguno)
  const restore = (avatarUrl: string | null) => {
    skipNextDebounceRef.current = true;
    resetBuilder();
    if (avatarUrl) restoreFromUrl(avatarUrl);
  };

  useEffect(() => {
    let isMounted = true;

    // Primero el avatar guardado en el backend; si no hay, el último elegido en este navegador
    // (al cerrar sesión se borra, así no pasa a la cuenta de otra persona).
    const restoreLocal = () => {
      if (localStorage.getItem('user_avatar_type') === 'INITIALS') return;
      const localAvatar = resolveAvatarUrl(localStorage.getItem('user_avatar'));
      if (isMounted && localAvatar) {
        skipNextDebounceRef.current = true;
        setSavedAvatarUrl(localAvatar);
        restoreFromUrl(localAvatar);
      }
    };

    const applyInitialAvatar = (rawAvatarUrl: string | null | undefined) => {
      if (!isMounted) return;
      const savedAvatar = resolveAvatarUrl(rawAvatarUrl);
      if (savedAvatar) {
        skipNextDebounceRef.current = true;
        setBackendAvatarUrl(savedAvatar);
        setSavedAvatarUrl(savedAvatar);
        restoreFromUrl(savedAvatar);
      } else {
        restoreLocal();
      }
    };

    if (initialAvatarUrl !== undefined) {
      applyInitialAvatar(initialAvatarUrl);
      return () => {
        isMounted = false;
      };
    }

    fetchPersonalProfile()
      .then((data) => applyInitialAvatar(data.avatarUrl))
      .catch(restoreLocal);

    return () => {
      isMounted = false;
    };
  }, [initialAvatarUrl]);


  const handleGenderChange = (value: 'all' | 'female' | 'male') => {
    setGender(value);
    setHairIndex(0);
    // Mostrar el pelo del género elegido en lugar del sombrero
    setHatStep(0);
    if (value === 'female') setFacialHairStep(0);
  };

  const handlePrevAvatar = () => {
    setAvatarIndex((prev) => prev - 1);
    if (avatarStyle === 'avataaars') {
      setHatStep(0);
      let activeHairList = AVATAAARS_ALL_HAIR;
      if (gender === 'female') activeHairList = AVATAAARS_FEMALE_HAIR;
      if (gender === 'male') activeHairList = AVATAAARS_MALE_HAIR;
      setHairIndex((prev) => (prev - 1 + activeHairList.length) % activeHairList.length);
    }
  };

  const handleNextAvatar = () => {
    setAvatarIndex((prev) => prev + 1);
    if (avatarStyle === 'avataaars') {
      setHatStep(0);
      let activeHairList = AVATAAARS_ALL_HAIR;
      if (gender === 'female') activeHairList = AVATAAARS_FEMALE_HAIR;
      if (gender === 'male') activeHairList = AVATAAARS_MALE_HAIR;
      setHairIndex((prev) => (prev + 1) % activeHairList.length);
    }
  };

  const handleClearAccessories = () => {
    setGlassesStep(0);
    setHatStep(0);
    setFacialHairStep(0);
  };

  const handleRandomizeAll = () => {
    setAvatarIndex(Math.floor(Math.random() * 10000));
    setBgColor(Math.floor(Math.random() * 16777215).toString(16).padStart(6, '0'));
    setHatColor(Math.floor(Math.random() * 16777215).toString(16).padStart(6, '0'));
    setGlassesColor(Math.floor(Math.random() * 16777215).toString(16).padStart(6, '0'));
    setFacialHairColor(Math.floor(Math.random() * 16777215).toString(16).padStart(6, '0'));
    setSkinColor(SKIN_COLORS[Math.floor(Math.random() * SKIN_COLORS.length)]);

    setHairIndex(Math.floor(Math.random() * AVATAAARS_ALL_HAIR.length));
    setClothingIndex(Math.floor(Math.random() * CLOTHING_LIST.length));
    setEyebrowIndex(Math.floor(Math.random() * EYEBROWS_LIST.length));
    setExpressionIndex(Math.floor(Math.random() * EXPRESSIONS.length));

    setGlassesStep(Math.floor(Math.random() * (GLASSES_LIST.length + 1)));
    setHatStep(Math.floor(Math.random() * (HATS_LIST.length + 1)));
    setFacialHairStep(Math.floor(Math.random() * (FACIAL_HAIR_LIST.length + 1)));
  };

  const buildCustomAvatarUrl = () => {
    if (avatarStyle === 'custom') {
      return customImageUrl || 'https://api.dicebear.com/9.x/avataaars/svg?seed=placeholder';
    }

    const baseUrl = `https://api.dicebear.com/9.x/${avatarStyle}/svg`;
    const params = new URLSearchParams({
      seed: `user_${avatarIndex}`,
      backgroundColor: bgColor,
      radius: '50',
    });

    if (avatarStyle === 'avataaars') {
      params.append('skinColor', skinColor);

      const currentExp = EXPRESSIONS[expressionIndex % EXPRESSIONS.length];
      params.append('mouth', currentExp.mouth);
      params.append('eyes', currentExp.eyes);

      const selectedClothing = CLOTHING_LIST[clothingIndex % CLOTHING_LIST.length];
      params.append('clothing', selectedClothing);

      params.append('eyebrows', EYEBROWS_LIST[eyebrowIndex % EYEBROWS_LIST.length]);

      if (hatStep > 0) {
        params.append('top', HATS_LIST[(hatStep - 1) % HATS_LIST.length]);
        params.append('hatColor', hatColor);
      } else {
        let activeHairList = AVATAAARS_ALL_HAIR;
        if (gender === 'female') activeHairList = AVATAAARS_FEMALE_HAIR;
        if (gender === 'male') activeHairList = AVATAAARS_MALE_HAIR;
        params.append('top', activeHairList[hairIndex % activeHairList.length]);
      }

      if (glassesStep > 0) {
        params.append('accessories', GLASSES_LIST[(glassesStep - 1) % GLASSES_LIST.length]);
        params.append('accessoriesColor', glassesColor);
        params.append('accessoriesProbability', '100');
      } else {
        params.append('accessoriesProbability', '0');
      }

      if (facialHairStep > 0) {
        params.append('facialHair', FACIAL_HAIR_LIST[(facialHairStep - 1) % FACIAL_HAIR_LIST.length]);
        params.append('facialHairColor', facialHairColor);
        params.append('facialHairProbability', '100');
      } else {
        params.append('facialHairProbability', '0');
      }
    }

    return `${baseUrl}?${params.toString()}`;
  };

  const currentAvatarUrl = buildCustomAvatarUrl();
  const [debouncedDiceBearUrl, setDebouncedDiceBearUrl] = useState<string>(() =>
    avatarStyle === 'custom' ? '' : currentAvatarUrl
  );

  useEffect(() => {
    if (avatarStyle === 'custom') return;
    if (skipNextDebounceRef.current) {
      skipNextDebounceRef.current = false;
      setDebouncedDiceBearUrl(currentAvatarUrl);
      return;
    }
    const timer = window.setTimeout(() => {
      setDebouncedDiceBearUrl(currentAvatarUrl);
    }, 150);
    return () => window.clearTimeout(timer);
  }, [avatarStyle, currentAvatarUrl]);

  const previewAvatarUrl = avatarStyle === 'custom' ? currentAvatarUrl : debouncedDiceBearUrl;

  // En el perfil, al guardar se vuelve a la vista del avatar con un aviso
  const finishProfileEdit = (avatarUrl: string | null) => {
    setSavedAvatarUrl(avatarUrl);
    onAvatarSaved?.(avatarUrl);
    restore(avatarUrl);
    setEditing(false);
    setSaveSuccess('Tu avatar se guardó correctamente.');
  };

  const handleSaveAndContinue = async () => {
    if (avatarStyle === 'custom' && !customImageFile && !customImageUrl) {
      setUploadError(
        onboarding
          ? 'Seleccioná una imagen antes de continuar o usá "Saltar este paso".'
          : 'Seleccioná una imagen antes de guardar.'
      );
      return;
    }

    const fileToUpload = avatarStyle === 'custom' ? customImageFile : null;
    const isUnchangedBackendAvatar =
      !fileToUpload && backendAvatarUrl !== null && currentAvatarUrl === backendAvatarUrl;

    setSaving(true);
    let savedUrl = currentAvatarUrl;
    if (!isUnchangedBackendAvatar) {
      try {
        savedUrl = await persistAvatarToBackend(currentAvatarUrl, fileToUpload);
        setBackendAvatarUrl(savedUrl);
        setCustomImageFile(null);
      } catch (err) {
        // Si falla el backend queda guardado en este navegador, como antes
        console.error('No se pudo guardar el avatar en el servidor:', err);
      }
    }
    localStorage.setItem('user_avatar_type', 'CUSTOM');
    localStorage.setItem('user_avatar', savedUrl);

    window.dispatchEvent(new CustomEvent('avatarUpdated', { detail: { avatarUrl: savedUrl } }));

    setSaving(false);

    if (onboarding) {
      navigate('/onboarding/interests');
    } else {
      finishProfileEdit(savedUrl);
    }
  };

  const handleSkipOrCancel = () => {
    if (onboarding) {
      localStorage.setItem('user_avatar_type', 'INITIALS');
      localStorage.removeItem('user_avatar');
      window.dispatchEvent(new CustomEvent('avatarUpdated', { detail: { avatarUrl: null } }));
      navigate('/onboarding/interests');
    } else {
      restore(savedAvatarUrl);
      setEditing(false);
    }
  };

  const isAnyAccessoryActive = hatStep > 0 || glassesStep > 0 || facialHairStep > 0;

  // Interfaz de construccion del Avatar
  const avatarBuilderMarkup = (
    <div className="avatar-builder">
      {/* Previsualización del Avatar */}
      <div className="avatar-preview-container">
        <div className="avatar-slider">
          {avatarStyle !== 'custom' && (
            <button
              type="button"
              className="avatar-nav-btn"
              onClick={handlePrevAvatar}
              title="Anterior"
            >
              ❮
            </button>
          )}

          <img
            src={previewAvatarUrl}
            alt="Vista previa del avatar"
            className="avatar-dicebear-preview"
          />

          {avatarStyle !== 'custom' && (
            <button
              type="button"
              className="avatar-nav-btn"
              onClick={handleNextAvatar}
              title="Siguiente"
            >
              ❯
            </button>
          )}
        </div>

        {avatarStyle !== 'custom' && (
          <button
            type="button"
            className="random-avatar-btn"
            onClick={handleRandomizeAll}
          >
            <Icon name="sparkles" size={15} /> Aleatorio
          </button>
        )}
      </div>

      {/* Panel de Opciones por Pestañas */}
      <div className="avatar-options">
        <div className="choice-chips tabs-row">
          <button
            type="button"
            className={activeTab === 'general' ? 'active' : ''}
            onClick={() => setActiveTab('general')}
          >
            <Icon name="grid" size={15} /> General
          </button>
          {avatarStyle === 'avataaars' && (
            <>
              <button
                type="button"
                className={activeTab === 'aspecto' ? 'active' : ''}
                onClick={() => setActiveTab('aspecto')}
              >
                <Icon name="users" size={15} /> Aspecto
              </button>
              <button
                type="button"
                className={activeTab === 'accesorios' ? 'active' : ''}
                onClick={() => setActiveTab('accesorios')}
              >
                <Icon name="search" size={15} /> Accesorios
              </button>
            </>
          )}
        </div>

        {/* TAB 1: GENERAL */}
        {activeTab === 'general' && (
          <>
            <strong>Estilo de Avatar / Foto</strong>
            <div className="choice-chips">
              {AVATAR_STYLES.map((style) => (
                <button
                  key={style.id}
                  type="button"
                  className={avatarStyle === style.id ? 'active' : ''}
                  onClick={() => {
                    setAvatarStyle(style.id);
                    setHairIndex(0);
                    setUploadError(null);
                  }}
                >
                  <Icon name={style.icon as IconName} size={15} />
                  {style.label}
                </button>
              ))}
            </div>

            {avatarStyle === 'custom' ? (
              <div className="custom-upload-box">
                <strong>Subir imagen de perfil</strong>
                <p>Formatos permitidos: JPG o PNG (Máx. 2 MB).</p>
                <input
                  type="file"
                  accept="image/png, image/jpeg"
                  onChange={handleImageUpload}
                  style={{ display: 'none' }}
                  id="avatar-file-upload"
                />
                <label htmlFor="avatar-file-upload" className="btn-upload">
                  <Icon name="building" size={16} /> Seleccionar Foto
                </label>

                <div className="form-error-slot" aria-live="polite">
                  {uploadError && (
                    <p className="inline-error-message" role="alert">
                      {uploadError}
                    </p>
                  )}
                </div>
              </div>
            ) : (
              <>
                {avatarStyle === 'avataaars' && (
                  <>
                    <strong>Filtro de género</strong>
                    <div className="choice-chips gender-chips">
                      {[
                        { label: 'Todos', value: 'all' },
                        { label: '♀', value: 'female' },
                        { label: '♂', value: 'male' },
                      ].map((g) => (
                        <button
                          key={g.value}
                          type="button"
                          className={gender === g.value ? 'active' : ''}
                          onClick={() => handleGenderChange(g.value as 'all' | 'female' | 'male')}
                        >
                          {g.label}
                        </button>
                      ))}
                    </div>
                  </>
                )}

                <strong>Color de Fondo</strong>
                <div className="color-options-container">
                  <div className="color-options">
                    {Object.entries(colorPresets).map(([name, hex]) => (
                      <button
                        key={name}
                        type="button"
                        aria-label={`Color ${name}`}
                        className={bgColor === hex ? 'active' : ''}
                        style={{ backgroundColor: `#${hex}` }}
                        onClick={() => setBgColor(hex)}
                      />
                    ))}
                  </div>
                  <label className="custom-color-picker">
                    🎨 Custom
                    <input
                      type="color"
                      value={`#${bgColor}`}
                      onChange={(e) => setBgColor(e.target.value.replace('#', ''))}
                    />
                  </label>
                </div>
              </>
            )}
          </>
        )}

        {/* TAB 2: ASPECTO */}
        {activeTab === 'aspecto' && avatarStyle === 'avataaars' && (
          <>
            <strong>Tono de Piel</strong>
            <div className="color-options">
              {SKIN_COLORS.map((hex) => (
                <button
                  key={hex}
                  type="button"
                  style={{ backgroundColor: `#${hex}` }}
                  className={skinColor === hex ? 'active' : ''}
                  onClick={() => setSkinColor(hex)}
                />
              ))}
            </div>

            <strong>Expresión Facial</strong>
            <div className="choice-chips expression-chips">
              {EXPRESSIONS.map((exp, idx) => (
                <button
                  key={exp.emoji}
                  type="button"
                  className={expressionIndex % EXPRESSIONS.length === idx ? 'active' : ''}
                  onClick={() => setExpressionIndex(idx)}
                >
                  {exp.emoji}
                </button>
              ))}
            </div>

            <strong>Tipo de Vestimenta</strong>
            <div className="choice-chips wide">
              <button
                type="button"
                className="active"
                onClick={() => setClothingIndex((prev) => (prev + 1) % CLOTHING_LIST.length)}
              >
                👕 Ropa ({clothingIndex + 1}/{CLOTHING_LIST.length})
              </button>
            </div>

            <strong>Cejas</strong>
            <div className="choice-chips wide">
              <button
                type="button"
                className="active"
                onClick={() => setEyebrowIndex((prev) => (prev + 1) % EYEBROWS_LIST.length)}
              >
                🤨 Cejas ({eyebrowIndex + 1}/{EYEBROWS_LIST.length})
              </button>
            </div>
          </>
        )}

        {/* TAB 3: ACCESORIOS */}
        {activeTab === 'accesorios' && avatarStyle === 'avataaars' && (
          <>
            <strong>Accesorios Independientes</strong>
            <div className="choice-chips wide">
              <button
                type="button"
                className={`chip-accessory ${
                  glassesStep === 0 && hatStep === 0 && facialHairStep === 0 ? 'active' : ''
                }`}
                onClick={handleClearAccessories}
              >
                <span className="chip-title">🚫 Ninguno</span>
              </button>

              <button
                type="button"
                className={`chip-accessory ${glassesStep > 0 ? 'active' : ''}`}
                onClick={() =>
                  setGlassesStep((prev) => (prev + 1) % (GLASSES_LIST.length + 1))
                }
              >
                <span className="chip-title">👓 Anteojos</span>
                {glassesStep > 0 && (
                  <span className="chip-counter">
                    ({glassesStep}/{GLASSES_LIST.length})
                  </span>
                )}
              </button>

              <button
                type="button"
                className={`chip-accessory ${hatStep > 0 ? 'active' : ''}`}
                onClick={() => setHatStep((prev) => (prev + 1) % (HATS_LIST.length + 1))}
              >
                <span className="chip-title">🎩 Sombrero</span>
                {hatStep > 0 && (
                  <span className="chip-counter">
                    ({hatStep}/{HATS_LIST.length})
                  </span>
                )}
              </button>

              <button
                type="button"
                className={`chip-accessory ${facialHairStep > 0 ? 'active' : ''}`}
                onClick={() =>
                  setFacialHairStep((prev) => (prev + 1) % (FACIAL_HAIR_LIST.length + 1))
                }
              >
                <span className="chip-title">🧔 Barba</span>
                {facialHairStep > 0 && (
                  <span className="chip-counter">
                    ({facialHairStep}/{FACIAL_HAIR_LIST.length})
                  </span>
                )}
              </button>
            </div>

            {isAnyAccessoryActive && (
              <>
                <strong>Colores de Accesorios Activos</strong>
                <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
                  {hatStep > 0 && (
                    <label className="custom-color-picker">
                      🎨 Sombrero
                      <input
                        type="color"
                        value={`#${hatColor}`}
                        onChange={(e) => setHatColor(e.target.value.replace('#', ''))}
                      />
                    </label>
                  )}

                  {glassesStep > 0 && (
                    <label className="custom-color-picker">
                      🎨 Anteojos
                      <input
                        type="color"
                        value={`#${glassesColor}`}
                        onChange={(e) => setGlassesColor(e.target.value.replace('#', ''))}
                      />
                    </label>
                  )}

                  {facialHairStep > 0 && (
                    <label className="custom-color-picker">
                      🎨 Barba
                      <input
                        type="color"
                        value={`#${facialHairColor}`}
                        onChange={(e) => setFacialHairColor(e.target.value.replace('#', ''))}
                      />
                    </label>
                  )}
                </div>
              </>
            )}
          </>
        )}
      </div>
    </div>
  );

  const footer = (
    <>
      <div />
      <button
        type="button"
        className="skip-action"
        onClick={handleSkipOrCancel}
      >
        Saltar este paso
      </button>

      <button
        type="button"
        className="btn btn--primary"
        onClick={handleSaveAndContinue}
        disabled={saving}
      >
        {saving ? 'Guardando...' : 'Continuar'}{' '}
        <Icon name="arrow" size={18} />
      </button>
    </>
  );

  
  // En el perfil se muestra en su propio contenedor, con el mismo constructor del registro
  if (!onboarding) {
    return (
      <section className="home-panel personal-summary profile-avatar">
        <div className="personal-summary-top">
          <div>
            <p className="home-eyebrow">AVATAR</p>
            <h2>Mi avatar</h2>
          </div>
          {!editing && (
            <button type="button" className="personal-edit-button" onClick={() => setEditing(true)}>
              Editar
            </button>
          )}
        </div>

        {editing ? (
          <>
            {avatarBuilderMarkup}
            <div className="personal-actions profile-avatar-actions">
              <button type="button" className="btn btn--secondary" onClick={handleSkipOrCancel}>
                Cancelar
              </button>
              <button type="button" className="btn btn--primary" disabled={saving} onClick={handleSaveAndContinue}>
                {saving ? 'Guardando...' : 'Guardar cambios'}
              </button>
            </div>
          </>
        ) : savedAvatarUrl ? (
          <img src={savedAvatarUrl} alt="Tu avatar" className="profile-avatar-image" />
        ) : (
          <p className="profile-avatar-empty">Todavía no elegiste un avatar.</p>
        )}

        {saveSuccess && (
          <div className="toast-notification toast-notification--success" role="status">
            {saveSuccess}
          </div>
        )}
      </section>
    );
  }

  return (
    <OnboardingLayout currentStep={2} completedSteps={1} footer={footer} showLogout>
      <p className="eyebrow">HACÉLO TUYO</p>
      <h2 className="title">Creá tu avatar</h2>
      <p className="lead">Personalizá tu avatar o subí una foto desde tu dispositivo.</p>
      {avatarBuilderMarkup}
    </OnboardingLayout>
  );
}