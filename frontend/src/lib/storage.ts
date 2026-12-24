const TOKEN_KEY = "seven-dg-token";
const PROFILE_KEY = "seven-dg-profile";

export type StoredProfile = {
  username: string;
  displayName: string;
  role: string;
  studentId?: number | null;
  studentCode?: string | null;
  classCode?: string | null;
  className?: string | null;
  featurePermissions?: string[];
};

export function getToken() {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string) {
  localStorage.setItem(TOKEN_KEY, token);
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY);
}

export function getProfile(): StoredProfile | null {
  const raw = localStorage.getItem(PROFILE_KEY);
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw) as StoredProfile;
  } catch {
    return null;
  }
}

export function setProfile(profile: StoredProfile) {
  localStorage.setItem(PROFILE_KEY, JSON.stringify(profile));
}

export function clearProfile() {
  localStorage.removeItem(PROFILE_KEY);
}
