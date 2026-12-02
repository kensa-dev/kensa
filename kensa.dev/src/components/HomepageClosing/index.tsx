import type { ReactNode } from 'react';
import Link from '@docusaurus/Link';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import { feasibilityTestUrl } from '@site/src/util/reportUrl';
import styles from './styles.module.css';

export default function HomepageClosing(): ReactNode {
    const { siteConfig } = useDocusaurusContext();
    const reportTest = feasibilityTestUrl(String(siteConfig.customFields?.reportBase), 'dark');

    return (
        <section className={styles.closing}>
            <div className="container">
                <p className={styles.eyebrow}>// Start</p>
                <h2 className={styles.heading}>Read a real report, then write your own.</h2>
                <div className={styles.buttons}>
                    <Link className={styles.ctaPrimary} to="/docs/category/quickstart-guide">
                        Get started
                    </Link>
                    <a className={styles.ctaSecondary} href={reportTest} target="_blank" rel="noopener noreferrer">
                        Browse a real report
                    </a>
                </div>
            </div>
        </section>
    );
}
