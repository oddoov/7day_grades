import { useEffect, useState } from "react";
import { publicAssetUrl } from "../lib/api";

export function BrandMark({ url, large = false }: { url?: string | null; large?: boolean }) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  return <span className={`brand-mark${large ? " large" : ""}`} aria-hidden="true">
    {url && !failed ? <img src={publicAssetUrl(url)} alt="" onError={() => setFailed(true)} /> : "7"}
  </span>;
}
