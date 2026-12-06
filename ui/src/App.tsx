import {Fragment, useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {Beaker, Loader2, Moon, PanelLeft, Sun} from 'lucide-react';
import {AppSidebar} from './components/AppSidebar';
import {SidebarInset, SidebarProvider} from "@/components/ui/sidebar";
import {ResizableHandle, ResizablePanel, ResizablePanelGroup} from "@/components/ui/resizable";
import {applySuiteHighlights, cn, isNative, loadJson, removeHighlightSpans, SUITE_HIGHLIGHT_CLASS, useNavigateWithSearch} from "@/lib/utils";
import {loadManifestOrFallback} from "@/lib/manifestLoader";
import {ImperativePanelHandle} from "react-resizable-panels";
import {ConfigContext, DEFAULT_CONFIG, KensaConfig} from "@/contexts/ConfigContext";
import {withReplayUrl} from "@/util/replayLink";
import {SourceContext} from "@/contexts/SourceContext";
import {useLocation, useSearchParams} from 'react-router-dom';
import {Index, Indices, SelectedIndex} from "@/types/Index";
import {TestDetail} from "@/types/Test";
import {EpicList} from './components/EpicList';
import {IssueList} from './components/IssueList';
import {CommandDialog, CommandEmpty, CommandGroup, CommandInput, CommandItem, CommandList,} from "@/components/ui/command"
import {Badge} from "@/components/ui/badge";
import {Breadcrumb, BreadcrumbItem, BreadcrumbList, BreadcrumbPage, BreadcrumbSeparator} from "@/components/ui/breadcrumb";
import {ActiveTest, TestContainer} from './components/TestContainer';
import {StateIcon} from './components/TestCard';
import {NotesCard} from './components/NotesCard';
import {SystemViewPage} from './components/SystemViewPage';
import {OverviewPage} from './components/OverviewPage';
import {TooltipProvider} from "@/components/ui/tooltip";
import {hasOpenDialog, shouldClearSearchOnEscape} from "@/util/escapeGuard";
import {FilterPrefix, nextQueryAfterFilterClick, nextQueryAfterTagClick, selectedTagsFromQuery} from "@/util/tagClick";
import {TagFilterProvider} from "@/contexts/TagFilterContext";
import {SuiteSearchProvider, type SuiteSearchResult} from "@/contexts/SuiteSearchContext";
import {SuiteSearchResults} from "@/components/SuiteSearchResults";
import {type MergedIndex} from "@/lib/suiteSearch";
import {loadTreeData, loadSearchIndexes, statusFor, type LoadStatus} from "@/lib/initialLoad";
import {nodeIdForLocation} from "@/util/suiteSearchNav";
import {overviewPathFor} from "@/util/overviewPath";
import {resolveFilterSelection} from "@/util/filterSelection";
import {filterRouteTarget, parseFilterRoute} from "@/util/filterRoute";
import {AnchorLink} from "@/components/AnchorLink";
import {EmbedPage} from "@/components/EmbedPage";
import {embedParams, embedTarget, parseEmbedRoute} from "@/util/embedRoute";
import {prefersDarkScheme} from "@/util/embedTheme";
import {applyTheme, initialTheme, next, readTheme, switchLabel} from "@/lib/theme";
import {anchorHash} from "@/util/anchorLink";
import {reportBase} from "@/util/linkBase";
import {collectLeaves, packageDepthFor} from "@/lib/overview";
import {findCommonPackage} from "@/utils/treeUtils";

const App = () => {
    const [config, setConfig] = useState<KensaConfig>(DEFAULT_CONFIG);
    const [isMounted, setIsMounted] = useState<boolean>(false);
    const [environment, setEnvironment] = useState<string>(() => localStorage.getItem('kensa-env') || "local");
    const [indices, setIndices] = useState<Indices>([]);
    const [aggregateComponentDiagramsBySource, setAggregateComponentDiagramsBySource] = useState<Record<string, string>>({});
    const [selectedIndex, setSelectedIndex] = useState<SelectedIndex | null>(null);
    const [testDetail, setTestDetail] = useState<TestDetail | null>(null);
    const [searchParams, setSearchParams] = useSearchParams();
    const location = useLocation();
    const searchQuery = searchParams.get("q") || "";
    const [testToExpand, setTestToExpand] = useState<string>("");
    const [matchingMethods, setMatchingMethods] = useState<string[]>([]);
    const [isLoading, setIsLoading] = useState<boolean>(false);
    const [loadStatus, setLoadStatus] = useState<LoadStatus>('loading');
    // `?theme=dark|light` lets a host that embeds the report match its own colour mode.
    // It wins over the stored preference for this load and is not written back to it.
    const themeParam = searchParams.get('theme');
    const themeFromUrl = themeParam === 'dark' || themeParam === 'light';
    // `#/embed/<id>` is the chromeless view for a host page. Its theme defaults to the
    // OS setting and, like `?theme=`, is never written back to the stored preference.
    const embedRoute = parseEmbedRoute(location.pathname);
    const embed = embedRoute ? {testId: embedRoute.testId, params: embedParams(searchParams)} : null;
    const [darkMode, setDarkMode] = useState<boolean>(() => initialTheme({
        embed: !!embed,
        embedTheme: embed?.params.theme ?? null,
        themeParam,
        stored: readTheme(),
        osDark: prefersDarkScheme(),
    }) === 'dark');
    const [isNativeMode, setIsNativeMode] = useState<boolean>(false);
    const [open, setOpen] = useState(false);
    const [commandQuery, setCommandQuery] = useState("");
    const [sourceConfigs, setSourceConfigs] = useState<Record<string, KensaConfig>>({});
    const [sourceUrls, setSourceUrls] = useState<Record<string, string>>({});
    const [jvmsBySource, setJvmsBySource] = useState<Record<string, number>>({});
    const [sourceTitles, setSourceTitles] = useState<Record<string, string>>({});
    const [mergedSearchIndex, setMergedSearchIndex] = useState<MergedIndex>({terms: []});
    const [suiteHighlightValue, setSuiteHighlightValue] = useState<string | null>(null);
    const [selectedResultKey, setSelectedResultKey] = useState<string | null>(null);
    const pendingSuiteHighlightRef = useRef<{testId: string; value: string} | null>(null);
    const searchInputRef = useRef<HTMLInputElement>(null);
    const [testToExpandInvocation, setTestToExpandInvocation] = useState<number>(-1);
    const [activeTest, setActiveTest] = useState<ActiveTest | null>(null);
    const pendingTestToExpandRef = useRef<{testId: string, method: string, invocation?: number} | null>(null);
    const searchQueryRef = useRef(searchQuery);
    const commandOpenRef = useRef(open);
    const suiteHighlightRef = useRef<string | null>(null);
    searchQueryRef.current = searchQuery;
    commandOpenRef.current = open;
    suiteHighlightRef.current = suiteHighlightValue;

    const navigate = useNavigateWithSearch();

    const isOverview = location.pathname === '/overview';
    const isSystemView = location.pathname === '/system-view';
    const overviewSourceId = searchParams.get('source') ?? indices[0]?.sourceId ?? null;
    const overviewSources = useMemo(
        () => indices.flatMap(index => index.type === 'project' && index.sourceId ? [{id: index.sourceId, title: index.displayName}] : []),
        [indices],
    );

    // Badge and tag clicks hold onSearchChange from the render they were memoised in.
    // setSearchParams navigates relative to the pathname of the render it came from, so a
    // stale copy would apply the query at wherever the report was first opened. Always
    // go through the latest one.
    const setSearchParamsRef = useRef(setSearchParams);
    setSearchParamsRef.current = setSearchParams;

    const onSearchChange = (query: string) => {
        setSearchParamsRef.current(prev => {
            if (query) prev.set("q", query);
            else prev.delete("q");
            return prev;
        }, {replace: true});

        if (!query) {
            setMatchingMethods([]);
        }
    };

    const onTagClick = useCallback(
        (tag: string, additive: boolean) => onSearchChange(nextQueryAfterTagClick(searchQueryRef.current, tag, additive)),
        [],
    );

    const onFilterClick = useCallback(
        (prefix: FilterPrefix, value: string, additive: boolean) => onSearchChange(nextQueryAfterFilterClick(searchQueryRef.current, prefix, value, additive)),
        [],
    );

    const selectedTags = useMemo(() => selectedTagsFromQuery(searchQuery), [searchQuery]);

    const handleFilterApplied = (firstTest: Index | null, firstMethod: string | null, matchingMethodsMap: Map<string, string[]>) => {
        // The overview and system view are source-level pages with no test selection to
        // move, so a filter change must not navigate away from them.
        if (isOverview || isSystemView) return;
        const pathTestId = location.pathname.match(/^\/test\/(.+)$/)?.[1] ?? null;
        const {testId, method} = resolveFilterSelection(pathTestId, firstTest, firstMethod, matchingMethodsMap);
        if (testId && testId !== pathTestId) {
            navigate(`/test/${testId}`, {replace: true});
        }
        setTestToExpand(method);
        setTestToExpandInvocation(-1);

        setMatchingMethods(testId ? matchingMethodsMap.get(testId) || [] : []);
    };

    useEffect(() => {
        setIsNativeMode(isNative());
    }, []);

    useEffect(() => {
        setIsMounted(true);
    }, []);

    useEffect(() => {
        localStorage.setItem('kensa-env', environment);
    }, [environment]);

    useEffect(() => {
        const id = location.pathname.match(/^\/test\/(.+)$/)?.[1] ?? parseEmbedRoute(location.pathname)?.testId;
        if (id && indices.length > 0) {
            if (id.startsWith('src:')) {
                setSelectedIndex(null);
                setTestDetail(null);
                return;
            }
            const node = findNodeById(indices, id);
            if (node) {
                setSelectedIndex({
                    id: node.id,
                    displayName: node.displayName,
                    testClass: node.testClass,
                    state: node.state,
                    sourceId: node.sourceId,
                });
                const method = searchParams.get('method');
                if (method) {
                    const invocationParam = searchParams.get('invocation');
                    pendingTestToExpandRef.current = { testId: node.id, method, invocation: invocationParam !== null ? Number(invocationParam) : undefined };
                }
                return;
            }
        }
        setSelectedIndex(null);
        setTestDetail(null);
    }, [location.pathname, location.search, indices]);

    useEffect(() => {
        if (location.pathname === '/' && indices.length > 0 && indices[0].sourceId) {
            navigate(overviewPathFor(location.search, indices[0].sourceId), {replace: true});
        }
    }, [location.pathname, location.search, indices]);

    useEffect(() => {
        const route = parseFilterRoute(location.pathname);
        const sourceId = indices[0]?.sourceId;
        if (!route || !sourceId) return;
        const target = filterRouteTarget(indices, route);
        if (target) {
            const params = new URLSearchParams({q: route.query});
            if (target.method) params.set('method', target.method);
            navigate('/test/' + target.testId + '?' + params.toString(), {replace: true});
        } else {
            navigate(overviewPathFor('?q=' + encodeURIComponent(route.query), sourceId), {replace: true});
        }
    }, [location.pathname, indices]);

    const sidebarRef = useRef<ImperativePanelHandle>(null);
    const contentRef = useRef<HTMLDivElement>(null);
    const [isSidebarCollapsed, setIsSidebarCollapsed] = useState(false);

    useEffect(() => {
        const handleKeyDown = (e: KeyboardEvent) => {
            const isMod = e.metaKey || e.ctrlKey;
            const tag = (e.target as HTMLElement)?.tagName;
            const isEditable = tag === "INPUT" || tag === "TEXTAREA" || (e.target as HTMLElement)?.isContentEditable;

            if (isMod && e.key === "k") {
                e.preventDefault();
                setOpen((prev) => !prev);
                return;
            }

            if (!isEditable && !isMod && e.key === "/") {
                e.preventDefault();

                if (isSidebarCollapsed) {
                    sidebarRef.current?.expand();
                }

                setTimeout(() => {
                    searchInputRef.current?.focus();
                    searchInputRef.current?.select();
                }, 50);
                return;
            }
        };

        window.addEventListener("keydown", handleKeyDown, true);
        return () => window.removeEventListener("keydown", handleKeyDown, true);
    }, [isSidebarCollapsed]);

    useEffect(() => {
        const handleEscape = (e: KeyboardEvent) => {
            if (e.key !== "Escape") return;

            const dialogOpen = hasOpenDialog();

            if (!dialogOpen && suiteHighlightRef.current) {
                e.preventDefault();
                setSuiteHighlightValue(null);
                return;
            }

            const clear = shouldClearSearchOnEscape({
                hasQuery: !!searchQueryRef.current,
                isCommandOpen: commandOpenRef.current,
                isDialogOpen: dialogOpen,
            });
            if (clear) {
                e.preventDefault();
                onSearchChange('');
            }
        };

        document.addEventListener("keydown", handleEscape, true);
        return () => document.removeEventListener("keydown", handleEscape, true);
    }, []);

    const findNodeById = (nodes: Indices, id: string): Index | null => {
        for (const node of nodes) {
            if (node.id === id) return node;
            if (node.children && node.children.length > 0) {
                const found = findNodeById(node.children, id);
                if (found) return found;
            }
        }
        return null;
    };

    const loadInitialData = useCallback(async () => {
        setLoadStatus('loading');
        const manifest = await loadManifestOrFallback();

        // Search index hydrates whenever it lands; the tree never waits on it.
        void loadSearchIndexes(manifest).then(setMergedSearchIndex);

        const treeData = await loadTreeData(manifest);

        const sourceConfigsMap: Record<string, KensaConfig> = Object.fromEntries(
            Object.entries(treeData.sourceConfigsMap).map(([id, cfg]) => [id, withReplayUrl(cfg, manifest)])
        );

        setSourceConfigs(sourceConfigsMap);
        setSourceUrls(treeData.urls);
        setSourceTitles(treeData.titles);
        setJvmsBySource(treeData.jvmsBySource);
        setIndices(treeData.roots);
        setAggregateComponentDiagramsBySource(treeData.diagramsBySource);
        // First source's config flows through ConfigContext until the user selects a test;
        // selection updates it via the selectedIndex effect below.
        const first = manifest.sources[0];
        if (first && sourceConfigsMap[first.id]) setConfig(sourceConfigsMap[first.id]);
        setLoadStatus(statusFor(treeData, manifest));
    }, []);

    useEffect(() => {
        void loadInitialData();
    }, [loadInitialData]);

    useEffect(() => setActiveTest(null), [selectedIndex]);

    useEffect(() => {
        if (!selectedIndex) return;

        const loadTestDetail = async () => {
            setIsLoading(true);
            setTestDetail(null);

            const sourceId = selectedIndex.sourceId;
            const baseUrl = sourceId ? (sourceUrls[sourceId] ?? '.') : '.';
            const localId = sourceId ? selectedIndex.id.replace(`${sourceId}::`, '') : selectedIndex.id;

            const data = await loadJson<TestDetail>(
                `results/${localId}.json`,
                `Test results (${selectedIndex.displayName})`,
                {baseUrl}
            );

            if (data) {
                setTestDetail(data);

                if (pendingTestToExpandRef.current?.testId === selectedIndex.id) {
                    setTestToExpand(pendingTestToExpandRef.current.method);
                    setTestToExpandInvocation(pendingTestToExpandRef.current.invocation ?? -1);
                    pendingTestToExpandRef.current = null;
                }

                if (pendingSuiteHighlightRef.current?.testId === selectedIndex.id) {
                    setSuiteHighlightValue(pendingSuiteHighlightRef.current.value);
                    pendingSuiteHighlightRef.current = null;
                }
            }

            setIsLoading(false);
        };

        void loadTestDetail();
    }, [selectedIndex, sourceUrls]);

    useEffect(() => {
        if (!selectedIndex?.sourceId) return;
        const cfg = sourceConfigs[selectedIndex.sourceId];
        if (cfg) setConfig(cfg);
    }, [selectedIndex, sourceConfigs]);

    useEffect(() => {
        const root = contentRef.current;
        if (!root) return;

        removeHighlightSpans(root, SUITE_HIGHLIGHT_CLASS);
        if (!suiteHighlightValue) return;

        const apply = () => {
            removeHighlightSpans(root, SUITE_HIGHLIGHT_CLASS);
            applySuiteHighlights(root, [suiteHighlightValue]);
        };

        // Apply once now, then re-apply once if content (expanded methods, interactions)
        // rendered after this commit. A live MutationObserver here ping-pongs with React
        // re-renders (e.g. hover state reverting injected spans) and flickers, so we instead
        // re-apply at most once, only when the highlight is still missing.
        const frame = window.requestAnimationFrame(apply);
        const settle = window.setTimeout(() => {
            if (!root.querySelector('.' + SUITE_HIGHLIGHT_CLASS)) apply();
        }, 400);

        return () => {
            window.cancelAnimationFrame(frame);
            window.clearTimeout(settle);
            removeHighlightSpans(root, SUITE_HIGHLIGHT_CLASS);
        };
    }, [suiteHighlightValue, testDetail, testToExpand, isLoading]);

    useEffect(() => {
        window.document.documentElement.classList.toggle("dark", darkMode);
    }, [darkMode]);

    // Follow the OS while nothing decides otherwise: an embed on `auto`, or a plain page with
    // no stored choice. A `?theme=` or a stored choice is the answer and this has nothing to say.
    // readTheme() is read on every render on purpose: the re-read after a press is what turns
    // followsOs off and detaches the OS listener; memoising it would leave the page tracking the
    // OS after the reader chose.
    const embedTheme = embed?.params.theme ?? null;
    const followsOs = embed ? embedTheme === 'auto' : !themeFromUrl && readTheme() === null;
    useEffect(() => {
        if (!followsOs || typeof window.matchMedia !== 'function') return;
        const query = window.matchMedia('(prefers-color-scheme: dark)');
        const onChange = (e: MediaQueryListEvent) => setDarkMode(e.matches);
        query.addEventListener('change', onChange);
        return () => query.removeEventListener('change', onChange);
    }, [followsOs]);

    const toggleSidebar = () => {
        const sidebar = sidebarRef.current;
        if (sidebar) {
            if (isSidebarCollapsed) {
                sidebar.expand();
            } else {
                sidebar.collapse();
            }
        }
    };

    const allTests = useMemo(() => {
        const tests: (Index & { projectName?: string, envName?: string })[] = [];
        const collect = (nodes: Indices, currentProject?: string) => {
            nodes.forEach(n => {
                const projectContext = n.type === 'project' ? n.displayName : currentProject;
                if (n.testClass) {
                    tests.push({...n, projectName: projectContext, envName: environment});
                }
                if (n.children) collect(n.children, projectContext);
            });
        };
        collect(indices);
        return tests;
    }, [indices, environment]);

    const handleTestLink = useCallback((ref: string) => {
        const dotIndex = ref.lastIndexOf('.');
        if (dotIndex === -1) {
            // No dot — could be a method in the current suite, or a class name
            const matchedSuite = allTests.find(t => t.testClass.split('.').pop() === ref);
            if (matchedSuite) {
                navigate(`/test/${matchedSuite.id}`);
            } else {
                setTestToExpand(ref);
            }
        } else {
            // ClassName.methodName — navigate to suite and expand method
            const className = ref.slice(0, dotIndex);
            const methodName = ref.slice(dotIndex + 1);
            const matchedSuite = allTests.find(t => t.testClass.split('.').pop() === className);
            if (matchedSuite) {
                if (selectedIndex?.id === matchedSuite.id) {
                    setTestToExpand(methodName);
                } else {
                    pendingTestToExpandRef.current = { testId: matchedSuite.id, method: methodName };
                    navigate(`/test/${matchedSuite.id}`);
                }
            }
        }
    }, [allTests, selectedIndex, navigate]);

    const handleSuiteSearchNavigate = useCallback((location: SuiteSearchResult) => {
        const nodeId = nodeIdForLocation(location);
        pendingSuiteHighlightRef.current = {testId: nodeId, value: location.value};
        setSelectedResultKey(`${nodeId}|${location.testMethod}|${location.invocation}`);

        if (selectedIndex?.id === nodeId) {
            setSuiteHighlightValue(location.value);
            setTestToExpand(location.testMethod);
            setTestToExpandInvocation(location.invocation);
            pendingSuiteHighlightRef.current = null;
        } else {
            setSuiteHighlightValue(null);
            pendingTestToExpandRef.current = {testId: nodeId, method: location.testMethod, invocation: location.invocation};
            navigate(`/test/${nodeId}?method=${encodeURIComponent(location.testMethod)}&invocation=${location.invocation}`);
        }
    }, [selectedIndex, navigate]);

    const filteredCommandTests = useMemo(() => {
        if (!commandQuery) return allTests;
        const search = commandQuery.toLowerCase();
        return allTests.filter(test =>
            test.displayName.toLowerCase().includes(search) ||
            test.testClass.toLowerCase().includes(search) ||
            test.projectName?.toLowerCase().includes(search)
        );
    }, [allTests, commandQuery]);

    const systemViewSourceId = searchParams.get('source') ?? Object.keys(aggregateComponentDiagramsBySource)[0];
    const systemViewDiagram = systemViewSourceId ? aggregateComponentDiagramsBySource[systemViewSourceId] ?? "" : "";

    const overviewPackageDepth = useMemo(() => {
        const sourceRoot = overviewSourceId ? indices.find(index => index.sourceId === overviewSourceId) : undefined;
        if (!sourceRoot) return 0;
        const sourceConfig = (overviewSourceId ? sourceConfigs[overviewSourceId] : undefined) ?? config;
        const root = sourceConfig.packageDisplayRoot
            ?? findCommonPackage(collectLeaves([sourceRoot]).map(leaf => leaf.classNode.testClass));
        return packageDepthFor(sourceConfig.packageDisplay, root);
    }, [indices, overviewSourceId, sourceConfigs, config]);

    const activeSourceBaseUrl = selectedIndex?.sourceId ? (sourceUrls[selectedIndex.sourceId] ?? '.') : '.';

    const sourceMetaById = useMemo(() => {
        const out: Record<string, { generatedAt?: string }> = {};
        for (const [id, cfg] of Object.entries(sourceConfigs)) {
            if (cfg.generatedAt) out[id] = {generatedAt: cfg.generatedAt};
        }
        return out;
    }, [sourceConfigs]);

    if (embed) {
        const {method, invocation} = embed.params;
        const target = indices.length > 0 ? embedTarget(indices, embed.testId, method) : null;
        const base = reportBase(config, window.location);
        const reportUrl = target && !target.found && target.missing === 'test'
            ? base
            : `${base}${anchorHash(embed.testId, method ?? undefined, invocation >= 0 ? invocation : undefined)}`;
        return (
            <ConfigContext.Provider value={config}>
                <SourceContext.Provider value={{baseUrl: activeSourceBaseUrl}}>
                    <TooltipProvider>
                        <EmbedPage
                            testId={embed.testId}
                            params={embed.params}
                            target={target}
                            selectedIndex={selectedIndex}
                            testDetail={testDetail}
                            isLoading={isLoading}
                            testToExpand={testToExpand}
                            invocationToExpand={testToExpandInvocation}
                            onTestLink={setTestToExpand}
                            reportUrl={reportUrl}
                        />
                    </TooltipProvider>
                </SourceContext.Provider>
            </ConfigContext.Provider>
        );
    }

    return (
        <ConfigContext.Provider value={config}>
            <SourceContext.Provider value={{baseUrl: activeSourceBaseUrl}}>
            <SuiteSearchProvider mergedIndex={mergedSearchIndex} highlightValue={suiteHighlightValue} onHighlightValue={setSuiteHighlightValue}>
            <TooltipProvider>
            <SidebarProvider>
            <TagFilterProvider onTagClick={onTagClick} onFilterClick={onFilterClick} selectedTags={selectedTags} query={searchQuery}>
                <CommandDialog open={open} onOpenChange={setOpen}>
                    <CommandInput
                        placeholder="Jump to test..."
                        value={commandQuery}
                        onValueChange={setCommandQuery}
                    />
                    <CommandList className="h-[400px] overflow-y-auto">
                        {filteredCommandTests.length === 0 && <CommandEmpty>No tests found.</CommandEmpty>}
                        <CommandGroup heading="Test Suites">
                            {filteredCommandTests.map((test) => (
                                <CommandItem
                                    key={`${test.projectName}-${test.id}`}
                                    value={test.id}
                                    onSelect={() => {
                                        navigate(`/test/${test.id}`);
                                        setOpen(false);
                                        setCommandQuery("");
                                    }}
                                    className="flex items-center gap-3 py-3"
                                >
                                    <div className={cn(
                                        "w-1.5 h-1.5 rounded-full shrink-0",
                                        test.state === 'Failed' ? "bg-destructive" : "bg-emerald-500/50"
                                    )}/>

                                    <div className="flex flex-col flex-1 min-w-0">
                                        <div className="flex items-center gap-2">
                                            <span className="font-semibold text-sm truncate">{test.displayName}</span>
                                            {test.state === 'Failed' && (
                                                <Badge variant="outline" className="text-[8px] h-3.5 px-1 border-destructive/30 text-destructive/70 bg-destructive/5 uppercase">
                                                    Failed
                                                </Badge>
                                            )}
                                        </div>
                                        <div className="flex items-center gap-1.5 text-[11px] text-muted-foreground font-mono truncate">
                                            <span className="text-primary font-bold uppercase">{test.envName}</span>
                                            <span>/</span>
                                            <span className="font-bold text-foreground/70">{test.projectName}</span>
                                            <span>/</span>
                                            <span>{test.testClass}</span>
                                        </div>
                                    </div>
                                </CommandItem>
                            ))}
                        </CommandGroup>
                    </CommandList>
                </CommandDialog>

                <div className="flex h-screen w-full bg-background font-sans overflow-hidden">
                    <ResizablePanelGroup direction="horizontal" className="h-full flex-1 min-w-0" autoSaveId="kensa-main-layout">

                        <ResizablePanel
                            ref={sidebarRef}
                            defaultSize={20}
                            minSize={15}
                            maxSize={40}
                            collapsible={true}
                            collapsedSize={0}
                            onCollapse={() => setIsSidebarCollapsed(true)}
                            onExpand={() => setIsSidebarCollapsed(false)}
                            className={cn(
                                "h-full overflow-visible",
                                isMounted && "transition-all duration-300"
                            )}
                        >
                            <AppSidebar
                                indices={indices}
                                loadStatus={loadStatus}
                                onRetry={loadInitialData}
                                sourceMetaById={sourceMetaById}
                                searchQuery={searchQuery}
                                onSearchChange={onSearchChange}
                                environment={environment}
                                onEnvChange={setEnvironment}
                                onSelect={(node, firstMatchingMethod, allMatchingMethods) => {
                                    if (node.id.startsWith('pkg:') || node.id.startsWith('src:')) {
                                        return;
                                    }
                                    if (node.type === 'overview' && node.sourceId) {
                                        navigate(overviewPathFor(location.search, node.sourceId));
                                        return;
                                    }
                                    if (node.type === 'system-view' && node.sourceId) {
                                        navigate(`/system-view?source=${encodeURIComponent(node.sourceId)}`);
                                        return;
                                    }

                                    if (selectedIndex?.id === node.id) {
                                        setTestToExpand(firstMatchingMethod || "");
                                        setTestToExpandInvocation(-1);
                                        setMatchingMethods(allMatchingMethods);
                                    } else {
                                        pendingTestToExpandRef.current = {
                                            testId: node.id,
                                            method: firstMatchingMethod || ""
                                        };
                                        setTestToExpand("");
                                        setMatchingMethods(allMatchingMethods);
                                        navigate(`/test/${node.id}`, {replace: true});
                                    }
                                }}
                                selectedId={selectedIndex?.id ?? null}
                                selectedResultKey={selectedResultKey}
                                isNative={isNativeMode}
                                inputRef={searchInputRef}
                                onFilterApplied={handleFilterApplied}
                            />
                        </ResizablePanel>

                        <ResizableHandle withHandle className={cn(
                            isSidebarCollapsed && "hidden",
                            !isSidebarCollapsed && "bg-border/50 hover:bg-primary/30 transition-colors w-1"
                        )}/>

                        <ResizablePanel defaultSize={80} className="flex flex-col h-full overflow-hidden">
                            <SidebarInset className="flex flex-col h-full overflow-hidden">
                                <header
                                    className={cn(
                                        "sticky top-0 z-10 flex h-16 shrink-0 items-center justify-between backdrop-blur px-4 border-b",
                                        selectedIndex?.state === "Passed"
                                            ? "bg-emerald-500/10 border-emerald-500/30"
                                            : selectedIndex?.state === "Failed"
                                                ? "bg-rose-500/10 border-rose-500/30"
                                                : selectedIndex?.state === "Disabled"
                                                    ? "bg-disabled/10 border-disabled/30"
                                                    : "bg-background/80 border-border"
                                    )}
                                >
                                    <div className="flex items-center gap-2">
                                        <button
                                            onClick={toggleSidebar}
                                            className="p-2 hover:bg-accent/50 rounded-md text-muted-foreground transition-colors mr-1"
                                        >
                                            <PanelLeft size={18} className={cn(isSidebarCollapsed && "opacity-50")}/>
                                        </button>

                                        {selectedIndex && (
                                            <div
                                                className={cn(
                                                    "flex flex-col py-1 ml-2",
                                                    "rounded-lg px-2 -mx-2 transition-colors",
                                                    "py-1.5 gap-0.5"
                                                )}
                                            >
                                                <Breadcrumb>
                                                    <BreadcrumbList className="font-mono text-[11px] tracking-wide text-muted-foreground flex-nowrap">
                                                        {selectedIndex.testClass.split('.').map((segment, i, arr) => {
                                                            const fullPackage = arr.slice(0, i + 1).join('.');
                                                            const pkgToken = `pkg:${fullPackage}`;
                                                            const tokens = searchQuery.split(/\s+/);
                                                            const isActive = tokens.includes(pkgToken);
                                                            const toggle = () => {
                                                                const without = tokens.filter(t => !t.startsWith('pkg:'));
                                                                onSearchChange(isActive ? without.join(' ').trim() : [...without, pkgToken].join(' ').trim());
                                                            };
                                                            return i < arr.length - 1 ? (
                                                                <Fragment key={i}>
                                                                    <BreadcrumbItem>
                                                                        <button
                                                                            onClick={toggle}
                                                                            className={cn(
                                                                                "transition-colors underline-offset-2",
                                                                                isActive
                                                                                    ? "text-accent-foreground underline"
                                                                                    : "text-neutral-600 dark:text-neutral-400 hover:text-accent-foreground hover:underline"
                                                                            )}
                                                                        >
                                                                            {segment}
                                                                        </button>
                                                                    </BreadcrumbItem>
                                                                    <BreadcrumbSeparator />
                                                                </Fragment>
                                                            ) : (
                                                                <BreadcrumbItem key={i}>
                                                                    <BreadcrumbPage className="font-mono text-[11px] font-semibold text-neutral-700 dark:text-neutral-200">{segment}</BreadcrumbPage>
                                                                </BreadcrumbItem>
                                                            );
                                                        })}
                                                    </BreadcrumbList>
                                                </Breadcrumb>
                                                <div className="group/anchor flex items-center gap-3">
                                                    {/* Two layers stacked in one grid cell: the class name slides up and out as the
                                                        active test's name slides in from below. A new key per test replays the entry. */}
                                                    <div className="grid overflow-hidden min-w-0">
                                                        <h1
                                                            className={cn(
                                                                "col-start-1 row-start-1 min-w-0 text-[14px] font-black truncate text-neutral-800 dark:text-neutral-100 leading-tight",
                                                                "transition-[transform,opacity] duration-200 ease-out motion-reduce:transition-none",
                                                                activeTest ? "-translate-y-full opacity-0 pointer-events-none" : "translate-y-0 opacity-100"
                                                            )}
                                                        >
                                                            {selectedIndex.displayName}
                                                        </h1>
                                                        {activeTest && (
                                                            <div
                                                                key={activeTest.test.testMethod}
                                                                className="col-start-1 row-start-1 min-w-0 flex animate-in fade-in slide-in-from-bottom-full duration-200 ease-out motion-reduce:animate-none"
                                                            >
                                                                <button
                                                                    onClick={activeTest.scrollTo}
                                                                    title="Scroll to this test"
                                                                    className="flex items-center gap-2 min-w-0 text-[14px] font-black text-neutral-800 dark:text-neutral-100 leading-tight hover:underline underline-offset-2"
                                                                >
                                                                    <StateIcon state={activeTest.test.state} size={14} />
                                                                    <span className="truncate">{activeTest.test.displayName}</span>
                                                                </button>
                                                            </div>
                                                        )}
                                                    </div>
                                                    <AnchorLink testId={selectedIndex.id} method={activeTest?.test.testMethod} />
                                                    <AnchorLink testId={selectedIndex.id} method={activeTest?.test.testMethod} embed />
                                                    <EpicList epics={testDetail?.epics} testState={selectedIndex.state} />
                                                    <IssueList issues={testDetail?.issues} testState={selectedIndex.state} />
                                                </div>
                                            </div>
                                        )}
                                    </div>

                                    <button
                                        onClick={() => {
                                            const chosen = next(darkMode ? 'dark' : 'light');
                                            if (!themeFromUrl && !embed) applyTheme(chosen);
                                            setDarkMode(chosen === 'dark');
                                        }}
                                        aria-label={switchLabel(darkMode ? 'dark' : 'light')}
                                        title={switchLabel(darkMode ? 'dark' : 'light')}
                                        className="p-2 hover:bg-accent/50 rounded-md text-muted-foreground transition-colors"
                                    >
                                        {darkMode ? <Sun size={16}/> : <Moon size={16}/>}
                                    </button>
                                </header>

                                <main ref={contentRef} className="flex-1 overflow-y-auto bg-muted/30">
                                    {isOverview && overviewSourceId ? (
                                        <OverviewPage
                                            sourceId={overviewSourceId}
                                            jvms={jvmsBySource[overviewSourceId]}
                                            indices={indices}
                                            searchQuery={searchQuery}
                                            onSearchChange={onSearchChange}
                                            packageDepth={overviewPackageDepth}
                                            sources={overviewSources}
                                            onSourceChange={(id) => navigate(overviewPathFor(location.search, id))}
                                            onNavigate={(classId, testMethod) => {
                                                const params = new URLSearchParams(location.search);
                                                if (testMethod) params.set('method', testMethod);
                                                else params.delete('method');
                                                params.delete('invocation');
                                                navigate(`/test/${classId}?${params.toString()}`);
                                            }}
                                        />
                                    ) : isSystemView ? (
                                        <SystemViewPage aggregateComponentDiagram={systemViewDiagram}/>
                                    ) : selectedIndex ? (
                                        <div className="p-6 lg:p-4">
                                            <div className="max-w-[1400px] mx-auto">
                                                {isLoading ? (
                                                    <div className="h-64 flex flex-col items-center justify-center text-muted-foreground">
                                                        <Loader2 size={32} className="animate-spin mb-2 text-primary"/>
                                                        <p>Loading result details...</p>
                                                    </div>
                                                ) : testDetail ? (
                                                    <div className="space-y-4">
                                                        {testDetail.notes && (
                                                            <NotesCard notes={testDetail.notes} onTestLink={handleTestLink} />
                                                        )}
                                                        <TestContainer
                                                            key={`${selectedIndex?.id}-${testToExpand}-${searchQuery}`}
                                                            tests={testDetail.tests}
                                                            testClass={testDetail.testClass}
                                                            testId={selectedIndex.id}
                                                            testToExpand={testToExpand}
                                                            invocationToExpand={testToExpandInvocation}
                                                            matchingMethods={matchingMethods}
                                                            onClearFilter={() => {
                                                                setMatchingMethods([]);
                                                            }}
                                                            scrollRootRef={contentRef}
                                                            onActiveTest={setActiveTest}
                                                        />
                                                    </div>
                                                ) : null}
                                            </div>
                                        </div>
                                    ) : (
                                        <div className="h-full flex flex-col items-center justify-center text-muted-foreground">
                                            <Beaker size={64} className="mb-4 opacity-10"/>
                                            <p className="text-xl font-light italic text-center">Select a test suite from the explorer<br/><span className="text-sm opacity-50">or use the environment switcher above</span></p>
                                        </div>
                                    )}
                                </main>
                            </SidebarInset>
                        </ResizablePanel>
                    </ResizablePanelGroup>
                    <SuiteSearchResults sourceTitles={sourceTitles} onNavigate={handleSuiteSearchNavigate} selectedNodeId={selectedIndex?.id ?? null} selectedResultKey={selectedResultKey} />
                </div>
            </TagFilterProvider>
            </SidebarProvider>
            </TooltipProvider>
            </SuiteSearchProvider>
            </SourceContext.Provider>
        </ConfigContext.Provider>
    );
};

export default App;
