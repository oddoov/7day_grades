import { useEffect, useState } from "react";
import { publicAssetUrl } from "../lib/api";

export function LakeMark({ url }: { url?: string | null }) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  return url && !failed
    ? <img className="lake-mark custom" src={publicAssetUrl(url)} alt="" onError={() => setFailed(true)} />
    : <span className="lake-mark" aria-hidden="true"><i /><i /><i /></span>;
}
