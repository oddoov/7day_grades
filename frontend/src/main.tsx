import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./app/App";
import { MotionConfig } from "framer-motion";
import "./styles/global.css";
import "./styles/design-system.css";
import "./styles/themes/human.css";
import "./styles/score-radar.css";
import "./styles/grade-analysis.css";
import "./styles/themes/lake.css";

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <BrowserRouter>
      <MotionConfig reducedMotion="user">
        <App />
      </MotionConfig>
    </BrowserRouter>
  </React.StrictMode>
);
