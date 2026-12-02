"use client";

import { useActionState } from "react";
import { devAdminLoginAction } from "@/features/auth/actions";
import styles from "./DevAdminLogin.module.css";

/**
 * 운영 배포 전 삭제 (#69): 개발 중 관리자 화면을 확인하기 위한 임시 버튼. 누구나 관리자가 된다.
 * 지울 때 LoginCard의 사용처와 features/auth의 loginAsDevAdmin·devAdminLoginAction도 함께 지운다
 */
export function DevAdminLogin() {
  const [state, action, pending] = useActionState(devAdminLoginAction, {});
  return (
    <form action={action} className={styles.box}>
      <button type="submit" disabled={pending} className={styles.button}>
        {pending ? "로그인 중" : "관리자로 로그인 (임시)"}
      </button>
      {state.error && (
        <p className={styles.error} role="alert">
          {state.error}
        </p>
      )}
    </form>
  );
}
